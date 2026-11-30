import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
const root = path.resolve('../contracts');
const candidate = process.argv.includes('--candidate');
const revision = candidate ? 'WORKING_TREE' : process.argv[2];
assert(candidate || /^[0-9a-f]{40}$/.test(revision || ''), 'Pass an explicit Contracts commit');
if (!candidate) {
 assert.equal(execFileSync('git',['rev-parse','HEAD'],{cwd:root,encoding:'utf8'}).trim(),revision);
 assert.equal(execFileSync('git',['status','--porcelain'],{cwd:root,encoding:'utf8'}).trim(),'','Commit target Contract first');
}
function files(d) { return fs.readdirSync(d,{withFileTypes:true}).flatMap(e=>e.isDirectory()?files(path.join(d,e.name)):[path.join(d,e.name)]); }
const entries = files(path.join(root,'api')).sort().map(file=>[path.relative(root,file).replaceAll('\\','/'),crypto.createHash('sha256').update(fs.readFileSync(file,'utf8').replaceAll('\r\n','\n')).digest('hex')]);
const rbac=JSON.parse(fs.readFileSync(path.join(root,'api/catalogs/rbac-v1.json')));
const duty=JSON.parse(fs.readFileSync(path.join(root,'api/catalogs/duty-templates-v1.json')));
fs.writeFileSync('tools/contracts.lock.json',JSON.stringify({sourceRevision:revision,candidate,catalogs:{rbac:rbac.catalogVersion,duty:duty.catalogVersion},files:Object.fromEntries(entries)},null,2)+'\n');
console.log(`Pinned ${entries.length} canonical files: ${revision}`);
