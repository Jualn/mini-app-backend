import fs from 'node:fs';
import { contextFiles, snapshot } from './contract-snapshot.mjs';
import crypto from 'node:crypto';
import assert from 'node:assert/strict';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
const lock=JSON.parse(fs.readFileSync(new URL('./contracts.lock.json',import.meta.url)));
export const contractsDirectory = process.env.JUALNCAMPUS_CONTRACTS_DIR
 ? resolve(process.env.JUALNCAMPUS_CONTRACTS_DIR) : fileURLToPath(new URL('../../contracts/', import.meta.url));
if(process.env.CI) assert.match(lock.sourceRevision,/^[0-9a-f]{40}$/,'CI requires a frozen Contract commit');
// CI assembles the locked files in its checkout. Local generation reads the same
// pair of commits, even when other modules have advanced the Contracts branch.
const checkout = contractsDirectory;
const inputs = new Map();
if (lock.adminContext) {
 assert.deepEqual(lock.adminContext.files,contextFiles);
 assert.match(lock.adminContext.revision,/^[0-9a-f]{40}$/);
 if (!process.env.CI && !process.env.JUALNCAMPUS_CONTRACTS_DIR) {
  const names = Object.keys(lock.files).filter(path => !contextFiles.includes(path));
  for (const [path,raw] of snapshot(checkout,lock.sourceRevision,names)) inputs.set(path,raw);
  for (const [path,raw] of snapshot(checkout,lock.adminContext.revision,contextFiles)) inputs.set(path,raw);
 }
}
export function readContractInput(path) {
 assert(Object.hasOwn(lock.files,path), 'Unknown Contract input: '+path);
 const raw=inputs.get(path) ?? fs.readFileSync(resolve(contractsDirectory,path),'utf8').replaceAll('\r\n','\n');
 assert.equal(crypto.createHash('sha256').update(raw).digest('hex'),lock.files[path],`Pinned Contract changed: ${path}`);
 return raw;
}
for(const path of Object.keys(lock.files))readContractInput(path);
export const provenance={sourceRevision:lock.sourceRevision,candidate:lock.candidate,catalogs:lock.catalogs,revisions:lock.adminContext?[lock.sourceRevision,lock.adminContext.revision]:[lock.sourceRevision],handoffs:[],status:'DEFINED'};
export const canonicalInputs={...lock,handoffs:[],files:Object.entries(lock.files).map(([path,sha256])=>({path,sha256}))};
