import fs from 'node:fs';
import crypto from 'node:crypto';
import assert from 'node:assert/strict';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
const lock=JSON.parse(fs.readFileSync(new URL('./contracts.lock.json',import.meta.url)));
export const contractsDirectory = process.env.JUALNCAMPUS_CONTRACTS_DIR
 ? resolve(process.env.JUALNCAMPUS_CONTRACTS_DIR) : fileURLToPath(new URL('../../contracts/', import.meta.url));
if(process.env.CI) assert.match(lock.sourceRevision,/^[0-9a-f]{40}$/,'CI requires a frozen Contract commit');
export function readContractInput(path) {
 const raw=fs.readFileSync(resolve(contractsDirectory,path),'utf8').replaceAll('\r\n','\n');
 assert.equal(crypto.createHash('sha256').update(raw).digest('hex'),lock.files[path],`Pinned Contract changed: ${path}`);
 return raw;
}
for(const path of Object.keys(lock.files))readContractInput(path);
export const provenance={sourceRevision:lock.sourceRevision,candidate:lock.candidate,catalogs:lock.catalogs,revisions:[lock.sourceRevision],handoffs:[],status:'DEFINED'};
export const canonicalInputs={...lock,handoffs:[],files:Object.entries(lock.files).map(([path,sha256])=>({path,sha256}))};
