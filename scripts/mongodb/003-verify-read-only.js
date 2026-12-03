/* Read-only catalog and schema boundary checks; $documents does not insert records. */
(function () {
  'use strict';
  if (db.getName() !== 'db_alerts') throw new Error('Expected db_alerts');
  const metadata = db.getCollectionInfos({name: 'alerts'})[0];
  if (!metadata || !metadata.options || !metadata.options.validator || !metadata.options.validator.$jsonSchema)
    throw new Error('alerts schema validator missing');
  if (metadata.options.validationLevel !== 'strict' || metadata.options.validationAction !== 'error')
    throw new Error('alerts validation must be strict/error');
  const indexes = db.getCollection('alerts').getIndexes();
  const required = ['alert_org_reporter_idx', 'alert_org_emergency_idx', 'alert_org_status_idx',
    'alert_org_priority_idx', 'alert_org_created_idx', 'alert_reporter_idx', 'alert_org_idx',
    'alert_emergency_idx', 'alert_status_idx', 'alert_priority_idx', 'alert_org_code_partial_uq',
    'alert_org_idempotency_partial_uq'];
  for (const name of required) if (!indexes.some(i => i.name === name)) throw new Error('Missing index ' + name);
  for (const name of ['alert_org_code_partial_uq', 'alert_org_idempotency_partial_uq']) {
    const index = indexes.find(i => i.name === name);
    if (!index.unique || !index.partialFilterExpression) throw new Error('Invalid unique partial index ' + name);
  }
  const schema = metadata.options.validator.$jsonSchema;
  const base = {organization_id: 'org-test', emisor_usuario_id: 'test-user', codigo: 'TEST-ONLY',
    tipo_emergencia: 'INCENDIO', ubicacion: {latitud: -90, longitud: 180}, estado: 'PENDIENTE', prioridad: 'ALTA'};
  const cases = [
    {name: 'valid boundary', value: base, valid: true},
    {name: 'valid opposite boundary', value: {...base, ubicacion: {latitud: 90, longitud: -180}}, valid: true},
    {name: 'missing organization', value: {...base, organization_id: null}, valid: false},
    {name: 'missing location', value: {...base, ubicacion: null}, valid: false},
    {name: 'latitude too large', value: {...base, ubicacion: {latitud: 90.1, longitud: 0}}, valid: false},
    {name: 'longitude too small', value: {...base, ubicacion: {latitud: 0, longitud: -180.1}}, valid: false},
    {name: 'invalid status', value: {...base, estado: 'NO_EXISTE'}, valid: false},
    {name: 'invalid priority', value: {...base, prioridad: 'URGENTISIMA'}, valid: false},
    {name: 'too long code', value: {...base, codigo: 'x'.repeat(101)}, valid: false},
    {name: 'invalid evidence URL', value: {...base, evidencias: [{tipo: 'IMAGE', url: 'file:///private'}]}, valid: false}
  ];
  for (const item of cases) {
    const result = db.aggregate([{$documents: [item.value]}, {$match: {$jsonSchema: schema}}, {$count: 'matched'}]).toArray();
    const accepted = result.length > 0 && result[0].matched === 1;
    if (accepted !== item.valid) throw new Error('Schema check failed: ' + item.name);
    print('PASS ' + item.name);
  }
  const queryChecks = [
    {name: 'alert_org_reporter_idx', filter: {organization_id: 'test', emisor_usuario_id: 'test'}},
    {name: 'alert_org_emergency_idx', filter: {organization_id: 'test', tipo_emergencia: 'INCENDIO'}},
    {name: 'alert_org_status_idx', filter: {organization_id: 'test', estado: 'PENDIENTE'}},
    {name: 'alert_org_priority_idx', filter: {organization_id: 'test', prioridad: 'ALTA'}}
  ];
  for (const check of queryChecks) {
    const explanation = db.getCollection('alerts').find(check.filter).hint(check.name).explain('executionStats');
    if (!JSON.stringify(explanation.queryPlanner.winningPlan).includes(check.name))
      throw new Error('Expected index not used: ' + check.name);
    print('PASS hinted explain ' + check.name);
  }
  printjson({database: db.getName(), collection: 'alerts', validation: 'strict/error',
    expectedIndexes: required.length, verifiedIndexes: required.length,
    documents: db.getCollection('alerts').countDocuments({})});
})();
