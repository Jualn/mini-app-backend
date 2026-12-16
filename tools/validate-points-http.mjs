import {readFileSync, writeFileSync, readdirSync} from 'node:fs';
import {createRequire} from 'node:module';
import {resolve} from 'node:path';
import assert from 'node:assert/strict';
import {readContractInput} from './contract-input.mjs';

const option = name => process.argv.find(value => value.startsWith(`--${name}=`))?.slice(name.length + 3);
const responseFile = process.argv.slice(2).find(value => !value.startsWith('--'));
const bundle = JSON.parse(readFileSync(option('bundle') || '../contracts/.validation/openapi.json', 'utf8'));
const revision = JSON.parse(readFileSync('tools/contracts.lock.json', 'utf8')).sourceRevision;
const canonical = readContractInput('api/openapi.yaml');
const sources = ['points', 'service-hours', 'points-program'];
// Keep the canonical paths and source refs paired, including YAML and JSON-style quoting.
const routeRef = /^ {2}(['"]?)(\/[^"'\s]+)\1:[ \t]*\r?\n {4}(['"]?)\$ref\3:[ \t]*(['"]?)\.\/paths\/([^/.]+)\.yaml#[^"'\s]+\4[ \t]*(?:#.*)?$/gm;
const paths = [...canonical.matchAll(routeRef)]
    .filter(match => sources.includes(match[5])).map(match => match[2]);
assert.ok(paths.length > 0, 'No service hours and points paths found in the pinned OpenAPI');

const controllerDir = 'src/main/java/cn/jualn/miniapp/module';
function controllers(dir) {
    return readdirSync(dir, {withFileTypes: true}).flatMap(entry => {
        const path = `${dir}/${entry.name}`;
        if (entry.isDirectory()) return controllers(path);
        return entry.name.endsWith('Controller.java') ? [path] : [];
    });
}
const files = controllers(`${controllerDir}/points/web`);
files.push(`${controllerDir}/activity/web/registration/ActivityRegistrationPolicyController.java`);
const taskWeb = `${controllerDir}/learningtask/web`;
files.push(`${taskWeb}/credit/LearningTaskCreditController.java`,
    `${taskWeb}/assignment/LearningTaskWindowController.java`,
    `${taskWeb}/credit/LearningTaskPointsOptionsController.java`);
const controllerSources = files.map(file => readFileSync(file, 'utf8')).filter(source => /@RestController\b/.test(source));
// Only annotated controllers contribute operations; shared prefixes are owned by PointsHttp.
const constantSources = [readFileSync(controllerDir + '/points/web/PointsHttp.java', 'utf8'), ...controllerSources];
const constants = new Map(constantSources.flatMap(source =>
    [...source.matchAll(/static final String (\w+)\s*=\s*([^;]+);/g)].map(match => [match[1], match[2]])));

function route(expression) {
    assert.ok(expression, 'Missing route constant');
    return expression.split(/\s*\+\s*/).map(part => part.startsWith('"') ? JSON.parse(part) : route(constants.get(part))).join('');
}

const registered = new Set();
for (const source of controllerSources) {
    const prefix = source.match(/@RequestMapping\("([^"]+)"\)/)?.[1] || '';
    for (const match of source.matchAll(/@(Get|Post|Put)Mapping(?:\((?:value\s*=\s*)?([^,)]+)[,)]|\s)/g)) {
        registered.add(`${match[1].toLowerCase()} ${prefix}${match[2] ? route(match[2].trim()) : ''}`);
    }
}
const expected = new Set(paths.flatMap(path => ['get', 'post', 'put'].filter(method => bundle.paths[path]?.[method])
    .map(method => `${method} ${path}`)));
assert.deepEqual([...registered].sort(), [...expected].sort(), 'Canonical and Backend route sets differ');

let checked = 0;
let redacted = 0;
const exercised = new Set();
if (responseFile) {
    const require = createRequire(resolve('../contracts/package.json'));
    const Ajv = require('ajv/dist/2020.js');
    const ajv = new Ajv.default({strict: false, allErrors: true, validateFormats: true});
    require('ajv-formats').default(ajv);
    const escape = value => value.replace(/[.*+?^$${}()|[\]\\]/g, '\\$&');
    for (const response of JSON.parse(readFileSync(responseFile, 'utf8'))) {
        const method = response.method.toLowerCase();
        const path = paths.find(template => bundle.paths[template]?.[method] &&
            new RegExp('^' + template.split(/(\{[^}]+\})/).map(part => part.startsWith('{') ? '[^/]+' : escape(part)).join('') + '$')
                .test(response.path.split('?')[0]));
        if (!path) continue;
        exercised.add(`${method} ${path}`);
        if (typeof response.body === 'string' && response.body.startsWith('<') && response.body.endsWith(' redacted>')) {
            redacted++;
            continue;
        }
        const actual = bundle.paths[path][method].responses[String(response.status)];
        const media = response.contentType?.split(';')[0] ||
            (response.status >= 400 ? 'application/problem+json' : 'application/json');
        const schema = actual?.content?.[media]?.schema;
        assert.ok(schema, `Undeclared status/media type ${response.method} ${response.path} ${response.status}`);
        const validate = ajv.compile(schema);
        assert.ok(validate(response.body), `${response.method} ${response.path}: ${ajv.errorsText(validate.errors)}`);
        checked++;
    }
    assert.ok(checked > 0, 'No matching response bodies were checked');
}
const result = {revision, routes: expected.size, operationsExercised: exercised.size, responsesChecked: checked,
    redactedBodiesNotSchemaChecked: redacted, status: 'PASS',
    boundary: responseFile ? 'Static routes and supplied HTTP evidence' : 'Static route parity only'};
const output = option('output');
if (output) writeFileSync(output, JSON.stringify(result, null, 2) + '\n');
console.log(JSON.stringify(result));
