import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {createRequire} from 'node:module';
import {resolve} from 'node:path';

const [contractsDirectory, evidenceFile = 'target/provider-http/responses.json'] = process.argv.slice(2);
assert.ok(contractsDirectory, 'Pass the directory containing the frozen Contracts bundle and dependencies');
const lock = JSON.parse(readFileSync(new URL('./http-foundation-contract.lock.json', import.meta.url)));
const contractLock = JSON.parse(readFileSync(new URL('./contracts.lock.json', import.meta.url)));
assert.equal(lock.sourceRevision, contractLock.sourceRevision, 'HTTP and authorization must use the same Contracts revision');
const raw = readFileSync(resolve(contractsDirectory, '.validation/openapi.json'));
assert.equal(createHash('sha256').update(raw).digest('hex'), lock.bundleSha256, 'Unexpected OpenAPI bundle digest');
const bundle = JSON.parse(raw);
const require = createRequire(resolve(contractsDirectory, 'package.json'));
const Ajv2020 = require('ajv/dist/2020.js').default;
const ajv = new Ajv2020({strict: false, allErrors: true});
require('ajv-formats').default(ajv);
const evidence = JSON.parse(readFileSync(evidenceFile));
assert.ok(Array.isArray(evidence) && evidence.length > 0, 'No Provider HTTP evidence');

for (const capture of evidence) {
    const {method, path, template, status, body} = capture;
    const expectedSegments = template.split('/');
    const actualSegments = path.split('/');
    assert.equal(actualSegments.length, expectedSegments.length, path);
    expectedSegments.forEach((segment, index) => {
        const pattern = segment.split(/(\{[^{}]+\})/)
            .map(part => part.startsWith('{') ? '.+' : part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'))
            .join('');
        assert.match(actualSegments[index], new RegExp(`^${pattern}$`), `${path} does not match ${template}`);
    });
    const operation = bundle.paths[template]?.[method.toLowerCase()];
    const response = operation?.responses?.[String(status)];
    const description = `${method} ${path} HTTP ${status}`;
    assert.ok(response, `Undeclared response: ${description}`);
    const headers = Object.fromEntries(Object.entries(capture.headers)
        .map(([key, value]) => [key.toLowerCase(), value]));
    for (const [key, constraint] of Object.entries(response.headers ?? {})) {
        if (constraint.required || constraint.schema?.const !== undefined) {
            assert.ok(headers[key.toLowerCase()] !== undefined, `${description} missing ${key}`);
        }
        const value = headers[key.toLowerCase()];
        if (value === undefined || !constraint.schema) continue;
        let decoded = value;
        if (constraint.schema.type === 'integer' && /^-?\d+$/.test(value)) {
            decoded = Number(value);
            assert.ok(Number.isSafeInteger(decoded), `${description} ${key} is out of range`);
        }
        const validHeader = ajv.compile(constraint.schema);
        assert.ok(validHeader(decoded), `${description} ${key}: ${ajv.errorsText(validHeader.errors)}`);
    }
    if (status === 204 || status === 304 || method === 'HEAD' || !response.content) {
        assert.equal(body, '', `${description} must have no body`);
        continue;
    }
    const media = headers['content-type']?.split(';')[0]?.trim();
    const schema = response.content?.[media]?.schema;
    assert.ok(schema, `${description} has undeclared media type ${media}`);
    const validBody = ajv.compile(schema);
    assert.ok(validBody(JSON.parse(body)), `${description}: ${ajv.errorsText(validBody.errors)}`);
}
console.log(`Verified ${evidence.length} Provider HTTP responses against ${lock.sourceRevision}`);
