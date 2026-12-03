'use strict';
// Offline safety checks for the mongosh migration; not a substitute for a MongoDB integration test.
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');
const path = require('path');
const source = fs.readFileSync(path.join(__dirname, '001-alerts-schema.js'), 'utf8');
function run({database = 'db_alerts', apply = false, exists = false, invalid = 0, legacy = 0, duplicate = 0, indexes = []} = {}) {
  const writes = [];
  let createdSchema;
  const col = {
    getIndexes: () => indexes,
    countDocuments: query => query.$nor ? invalid : query._class ? legacy : 0,
    aggregate: () => ({toArray: () => duplicate ? [{groups: duplicate}] : []}),
    createIndex: (keys, options) => writes.push({keys, options})
  };
  const db = {
    getName: () => database,
    getCollectionNames: () => exists ? ['alerts'] : [],
    getCollection: () => col,
    getCollectionInfos: () => [{options: {}}],
    createCollection: (name, options) => { writes.push({name, options}); createdSchema = options.validator.$jsonSchema; },
    runCommand: command => { writes.push(command); return {ok: 1}; }
  };
  const context = {db, APPLY_DB_ALERTS: apply, printjson: () => {}, print: () => {}};
  return {execute: () => vm.runInNewContext(source, context), writes, schema: () => createdSchema};
}
const dry = run(); dry.execute(); assert.strictEqual(dry.writes.length, 0, 'default must not write');
assert.throws(() => run({database: 'other', apply: true}).execute(), /Expected db_alerts/);
for (const options of [{invalid: 1}, {legacy: 1}, {duplicate: 1}]) {
  const preflight = run({apply: true, exists: true, ...options});
  assert.throws(() => preflight.execute(), /Preflight failed/); assert.strictEqual(preflight.writes.length, 0);
}
const conflict = run({apply: true, exists: true, indexes: [{name:'alert_org_code_idx', key:{organization_id:1,codigo:1}, unique:true, sparse:true}]});
assert.throws(() => conflict.execute(), /Preflight failed/); assert.strictEqual(conflict.writes.length, 0);
const fresh = run({apply: true}); fresh.execute();
assert(fresh.schema().required.includes('ubicacion'));
assert.strictEqual(fresh.schema().properties.ubicacion.properties.latitud.minimum, -90);
assert.strictEqual(fresh.schema().properties.ubicacion.properties.longitud.maximum, 180);
const unique = fresh.writes.filter(w => w.options && w.options.unique);
assert.strictEqual(unique.length, 2); assert(unique.every(w => w.options.partialFilterExpression));
const cleanupSource = fs.readFileSync(path.join(__dirname, '002-remove-root-class.js'), 'utf8');
function cleanup(apply, confirmed) {
  const writes = [];
  const db = {getName: () => 'db_alerts', getCollectionNames: () => ['alerts'],
    getCollection: () => ({countDocuments: () => 2, updateMany: (query, update) => {
      writes.push({query, update}); return {matchedCount: 2, modifiedCount: 2};
    }})};
  return {execute: () => vm.runInNewContext(cleanupSource,
    {db, APPLY_REMOVE_CLASS: apply, BACKUP_CONFIRMED: confirmed, printjson: () => {}}), writes};
}
const preview = cleanup(false, false); preview.execute(); assert.strictEqual(preview.writes.length, 0);
const noBackup = cleanup(true, false); assert.throws(() => noBackup.execute(), /backup/); assert.strictEqual(noBackup.writes.length, 0);
const approved = cleanup(true, true); approved.execute();
assert.strictEqual(approved.writes.length, 1);
assert.deepStrictEqual(Object.keys(approved.writes[0].update.$unset), ['_class']);
console.log('Mongo migration safety checks passed (offline mocks).');
