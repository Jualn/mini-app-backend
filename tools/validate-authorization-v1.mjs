import fs from 'node:fs';
import assert from 'node:assert/strict';
import {readContractInput} from './contract-input.mjs';
for (const name of ['rbac-v1','duty-templates-v1']) {
 const expected=JSON.parse(readContractInput(`api/catalogs/${name}.json`));
 const actual=JSON.parse(fs.readFileSync(`src/main/resources/rbac/${name}.json`));
 assert.deepEqual(actual,expected,`Backend catalog differs: ${name}`);
}
console.log('Frozen Contracts and Backend definitions match');
