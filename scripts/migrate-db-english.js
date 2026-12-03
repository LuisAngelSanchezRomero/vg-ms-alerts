// Renames the Mongo databases, collections and fields of vg-ms-auth, vg-ms-users, vg-ms-penalties
// and vg-ms-municipalities from Spanish to English (all live in the same cluster).
//
//   mongosh "<cluster-uri>" --file scripts/migrate-db-english.js                  copy to the new names
//   MODE=rollback mongosh "<cluster-uri>" --file scripts/migrate-db-english.js    undo (old data is untouched)
//   MODE=cleanup CONFIRM=yes mongosh "<cluster-uri>" --file ...                   drop the old data once verified
//
// Migrate copies documents (old databases stay as backup), so it can be rolled back until cleanup.
// db_auth.roles is migrated in place: the original is first renamed to roles_backup_es.

const MODE = process.env.MODE || 'migrate';
const BACKUP_SUFFIX = '_backup_es';

const ENCODED_MIGRATION_PLAN =
  'W3siZnJvbSI6WyJkYl91c3VhcmlvcyIsInVzdWFyaW9zIl0sInRvIjpbImRiX3VzZXJzIiwidXNlcnMiXSwiZmllbGRzIjp7InJvbGVzX2lkcyI6InJvbGVfaWRzIiwiZW50aWRhZF9wZXJ0ZW5lY2llbnRlX2lkIjoiaW5zdGl0dXRpb25faWQiLCJtdW5pY2lwYWxpZGFkX2lkIjoibXVuaWNpcGFsaXR5X2lkIiwibm9tYnJlcyI6ImZpcnN0X25hbWUiLCJhcGVsbGlkb3MiOiJsYXN0X25hbWUiLCJ0ZWxlZm9ubyI6InBob25lIiwiZXN0YWRvIjoic3RhdHVzIiwiYWNjZXNvX2FwcF9hbGVydGFzIjoiYWxlcnRfYXBwX2FjY2VzcyIsImZvdG9fcGVyZmlsX3VybCI6InByb2ZpbGVfcGhvdG9fdXJsIiwiZm90b19wZXJmaWxfcHVibGljX2lkIjoicHJvZmlsZV9waG90b19wdWJsaWNfaWQiLCJ2ZXJpZmljYWNpb25fbGl2ZW5lc3NfZXN0YWRvIjoibGl2ZW5lc3NfdmVyaWZpY2F0aW9uX3N0YXR1cyIsInZlcmlmaWNhY2lvbl9yZW5pZWNfZXN0YWRvIjoicmVuaWVjX3ZlcmlmaWNhdGlvbl9zdGF0dXMiLCJyZWdpc3Ryb19zb2xpY2l0YWRvX2VuIjoicmVnaXN0cmF0aW9uX3JlcXVlc3RlZF9hdCIsInJlZ2lzdHJvX3JldmlzYWRvX2VuIjoicmVnaXN0cmF0aW9uX3Jldmlld2VkX2F0IiwicmVnaXN0cm9fcmV2aXNhZG9fcG9yIjoicmVnaXN0cmF0aW9uX3Jldmlld2VkX2J5IiwicmVnaXN0cm9fcmVjaGF6b19tb3Rpdm8iOiJyZWdpc3RyYXRpb25fcmVqZWN0aW9uX3JlYXNvbiIsImNyZWFkb19lbiI6ImNyZWF0ZWRfYXQifX0seyJmcm9tIjpbImRiX2F1dGgiLCJyb2xlcyJdLCJ0byI6WyJkYl9hdXRoIiwicm9sZXMiXSwiZmllbGRzIjp7Im5vbWJyZV9yb2wiOiJyb2xlX25hbWUiLCJlc3RhZG8iOiJzdGF0dXMiLCJkZXNjcmlwY2lvbiI6ImRlc2NyaXB0aW9uIiwiY3JlYWRvX2VuIjoiY3JlYXRlZF9hdCJ9fSx7ImZyb20iOlsiZGJfY2FzdGlnb3MiLCJjYXN0aWdvcyJdLCJ0byI6WyJkYl9wZW5hbHRpZXMiLCJwZW5hbHRpZXMiXSwiZmllbGRzIjp7InVzdWFyaW9faWQiOiJ1c2VyX2lkIiwibml2ZWxfY2FzdGlnbyI6InBlbmFsdHlfbGV2ZWwiLCJhZHZlcnRlbmNpYXNfYWN1bXVsYWRhcyI6ImFjY3VtdWxhdGVkX3dhcm5pbmdzIiwiZmVjaGFfZmluX2Jsb3F1ZW9fdGVtcG9yYWwiOiJ0ZW1wb3JhcnlfYmxvY2tfZW5kc19hdCIsInN1c3BlbmRpZG9fcGVybWFuZW50ZSI6InBlcm1hbmVudGx5X3N1c3BlbmRlZCIsIm1vdGl2b191bHRpbW9fY2FzdGlnbyI6Imxhc3RfcGVuYWx0eV9yZWFzb24iLCJzeW5jX2VzdGFkbyI6InN5bmNfc3RhdHVzIiwic3luY19lc3RhZG9fdXN1YXJpbyI6InN5bmNfdXNlcl9zdGF0dXMiLCJzeW5jX2ludGVudG9zIjoic3luY19hdHRlbXB0cyIsInN5bmNfdWx0aW1vX2Vycm9yIjoic3luY19sYXN0X2Vycm9yIiwic3luY19hY3R1YWxpemFkb19lbiI6InN5bmNfdXBkYXRlZF9hdCJ9fSx7ImZyb20iOlsiZGJfY2FzdGlnb3MiLCJjYXN0aWdvc19oaXN0b3JpYWwiXSwidG8iOlsiZGJfcGVuYWx0aWVzIiwicGVuYWx0eV9oaXN0b3J5Il0sImZpZWxkcyI6eyJ1c3VhcmlvX2lkIjoidXNlcl9pZCIsIm5vbWJyZXNfY29tcGxldG9zIjoiZnVsbF9uYW1lIiwibXVuaWNpcGFsaWRhZF9pZCI6Im11bmljaXBhbGl0eV9pZCIsImVudGlkYWRfaWQiOiJlbnRpdHlfaWQiLCJpbmNpZGVudGVfaWQiOiJpbmNpZGVudF9pZCIsImFsZXJ0YV9pZCI6ImFsZXJ0X2lkIiwiYXBsaWNhZG9fcG9yIjoiYXBwbGllZF9ieSIsImFjY2lvbiI6ImFjdGlvbiIsIm5pdmVsX2FudGVyaW9yIjoicHJldmlvdXNfbGV2ZWwiLCJuaXZlbF9udWV2byI6Im5ld19sZXZlbCIsIm1vdGl2byI6InJlYXNvbiIsImNyZWFkb19lbiI6InJlY29yZGVkX2F0In19LHsiZnJvbSI6WyJkYl9tdW5pY2lwYWxpZGFkZXMiLCJtdW5pY2lwYWxpZGFkZXMiXSwidG8iOlsiZGJfbXVuaWNpcGFsaXRpZXMiLCJtdW5pY2lwYWxpdGllcyJdLCJmaWVsZHMiOnsicmF6b25fc29jaWFsIjoiYnVzaW5lc3NfbmFtZSIsInRlbGVmb25vIjoicGhvbmUiLCJkaXJlY2Npb24iOiJhZGRyZXNzIiwidWJpY2FjaW9uIjoibG9jYXRpb24iLCJ0aXBvIjoidHlwZSIsImVzdGFkbyI6InN0YXR1cyJ9fV0=';

const PLAN = JSON.parse(Buffer.from(ENCODED_MIGRATION_PLAN, 'base64').toString('utf8'));

const coll = ([dbName, name]) => db.getSiblingDB(dbName).getCollection(name);
const exists = ([dbName, name]) => db.getSiblingDB(dbName).getCollectionNames().includes(name);
const inPlace = (step) => step.from.join('.') === step.to.join('.');
const backupOf = ([dbName, name]) => [dbName, name + BACKUP_SUFFIX];

/** Top-level keys only: every mapped field is top-level. Fails instead of overwriting a key. */
function renameKeys(doc, map) {
  const out = {};
  for (const [key, value] of Object.entries(doc || {})) {
    const target = map[key] || key;
    if (target in out) throw new Error(`Key collision on ${target} in ${JSON.stringify(doc._id)}`);
    out[target] = value;
  }
  return out;
}

const defaultIndexName = (key) => Object.entries(key).map(([k, v]) => `${k}_${v}`).join('_');

/** Keeps custom names; regenerates Mongo/Spring default names so the apps find their indexes. */
function indexName(index, newKey, map) {
  const oldKeys = Object.keys(index.key);
  if (index.name === defaultIndexName(index.key)) return defaultIndexName(newKey);
  if (oldKeys.length === 1 && index.name === oldKeys[0]) return map[oldKeys[0]] || oldKeys[0];
  return oldKeys.reduce((name, k) => (map[k] ? name.replace(k, map[k]) : name), index.name);
}

function copyIndexes(source, target, map) {
  for (const index of source.getIndexes()) {
    if (index.name === '_id_') continue;
    const key = renameKeys(index.key, map);
    const options = { name: indexName(index, key, map) };
    for (const opt of ['unique', 'sparse', 'expireAfterSeconds', '2dsphereIndexVersion', 'collation']) {
      if (index[opt] !== undefined) options[opt] = index[opt];
    }
    if (index.partialFilterExpression) options.partialFilterExpression = renameKeys(index.partialFilterExpression, map);
    target.createIndex(key, options);
    print(`    index ${index.name} -> ${options.name} ${JSON.stringify(key)}`);
  }
}

function migrate(step) {
  let from = step.from;
  if (inPlace(step)) {
    if (exists(backupOf(step.from))) throw new Error(`${backupOf(step.from).join('.')} exists: already migrated?`);
    coll(step.from).renameCollection(step.from[1] + BACKUP_SUFFIX);
    from = backupOf(step.from);
  }
  const source = coll(from);
  const target = coll(step.to);
  if (target.countDocuments({}) > 0) throw new Error(`${step.to.join('.')} is not empty: already migrated?`);

  let batch = [];
  for (const doc of source.find()) {
    batch.push(renameKeys(doc, step.fields));
    if (batch.length === 500) { target.insertMany(batch); batch = []; }
  }
  if (batch.length) target.insertMany(batch);
  copyIndexes(source, target, step.fields);

  const before = source.countDocuments({});
  const after = target.countDocuments({});
  if (before !== after) throw new Error(`Count mismatch ${from.join('.')}=${before} ${step.to.join('.')}=${after}`);
  print(`OK ${from.join('.')} -> ${step.to.join('.')} (${after} docs)`);
}

function rollback(step) {
  if (inPlace(step)) {
    if (!exists(backupOf(step.from))) return print(`skip ${step.from.join('.')}: no backup`);
    coll(step.to).drop();
    coll(backupOf(step.from)).renameCollection(step.from[1]);
  } else {
    coll(step.to).drop();
  }
  print(`ROLLBACK ${step.to.join('.')} -> ${step.from.join('.')}`);
}

function cleanup(step) {
  if (process.env.CONFIRM !== 'yes') throw new Error('cleanup drops the old data: set CONFIRM=yes');
  const old = inPlace(step) ? backupOf(step.from) : step.from;
  if (!exists(old)) return print(`skip ${old.join('.')}: already dropped`);
  const copied = exists(step.to) ? coll(step.to).countDocuments({}) : -1;
  if (copied < coll(old).countDocuments({})) throw new Error(`${step.to.join('.')} is missing data: run migrate first`);
  coll(old).drop();
  print(`DROPPED ${old.join('.')}`);
}

const action = { migrate, rollback, cleanup }[MODE];
if (!action) throw new Error(`Unknown MODE=${MODE} (migrate | rollback | cleanup)`);
for (const step of MODE === 'rollback' ? [...PLAN].reverse() : PLAN) action(step);
print(`Done: ${MODE}`);
