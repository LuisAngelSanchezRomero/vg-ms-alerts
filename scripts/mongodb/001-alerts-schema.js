/* db_alerts.alerts contract, v1. Dry-run by default; see docs/base-datos-alerts.md. */
(function () {
  "use strict";
  if (db.getName() !== "db_alerts") throw new Error("Expected db_alerts; no changes made");
  const apply = typeof APPLY_DB_ALERTS !== "undefined" && APPLY_DB_ALERTS === true;
  const str = (max) => ({bsonType: ["string", "null"], maxLength: max});
  const schema = {
    bsonType: "object",
    required: ["organization_id", "emisor_usuario_id", "codigo", "tipo_emergencia", "ubicacion"],
    properties: {
      organization_id: {bsonType: "string", minLength: 1, maxLength: 50},
      emisor_usuario_id: {bsonType: "string", minLength: 1, maxLength: 50},
      codigo: {bsonType: "string", minLength: 1, maxLength: 100},
      tipo_emergencia: {bsonType: "string", maxLength: 50, pattern: "(?i)^(ACCIDENTE_TRANSITO|INCENDIO|SALUD|ROBO|VIOLENCIA|SEGURIDAD|DESASTRE_NATURAL|EMERGENCIA_MEDICA|EXPLOSION|PANICO|MEDICA|VIOLENCIA_GENERO|OTRO)$"},
      ubicacion: {bsonType: "object", required: ["latitud", "longitud"], properties: {
        latitud: {bsonType: ["double", "int", "long", "decimal"], minimum: -90, maximum: 90},
        longitud: {bsonType: ["double", "int", "long", "decimal"], minimum: -180, maximum: 180},
        direccion: str(255), referencia: str(255)
      }},
      estado: {bsonType: ["string", "null"], maxLength: 30, pattern: "(?i)^(PENDIENTE|EN_PROCESO|ATENDIDA|DESCARTADA|CANCELADA|RESUELTA|PENDING|IN_PROCESS|ATTENDED|DISCARDED|CANCELLED)$"},
      prioridad: {bsonType: ["string", "null"], maxLength: 20, pattern: "(?i)^(BAJA|MEDIA|ALTA|CRITICA)$"},
      idempotency_key: str(200), municipalidad_id: str(50), ubigeo: str(20),
      creado_en: {bsonType: ["date", "null"]}, actualizado_en: {bsonType: ["date", "null"]},
      created_at: {bsonType: ["date", "null"]}, updated_at: {bsonType: ["date", "null"]},
      evidencias: {bsonType: ["array", "null"], items: {bsonType: "object", required: ["tipo"], properties: {
        tipo: {bsonType: "string", minLength: 1, maxLength: 30}, contenido: str(255),
        url: {bsonType: ["string", "null"], maxLength: 500, pattern: "(?i)^https?://\\S+$"},
        public_id: str(100), descripcion: str(500), alerta_origen_id: str(50), creado_en: {bsonType: ["date", "null"]}
      }}}
    }
  };
  const definitions = [
    {key: {organization_id: 1, emisor_usuario_id: 1}, name: "alert_org_reporter_idx"},
    {key: {organization_id: 1, tipo_emergencia: 1}, name: "alert_org_emergency_idx"},
    {key: {organization_id: 1, estado: 1}, name: "alert_org_status_idx"},
    {key: {organization_id: 1, prioridad: 1}, name: "alert_org_priority_idx"},
    {key: {organization_id: 1, creado_en: -1}, name: "alert_org_created_idx"},
    {key: {emisor_usuario_id: 1}, name: "alert_reporter_idx"},
    {key: {organization_id: 1}, name: "alert_org_idx"},
    {key: {tipo_emergencia: 1}, name: "alert_emergency_idx"},
    {key: {estado: 1}, name: "alert_status_idx"},
    {key: {prioridad: 1}, name: "alert_priority_idx"},
    {key: {organization_id: 1, codigo: 1}, name: "alert_org_code_partial_uq", unique: true,
      partialFilterExpression: {organization_id: {$type: "string"}, codigo: {$type: "string"}}},
    {key: {organization_id: 1, idempotency_key: 1}, name: "alert_org_idempotency_partial_uq", unique: true,
      partialFilterExpression: {organization_id: {$type: "string"}, idempotency_key: {$type: "string"}}}
  ];
  const collections = db.getCollectionNames();
  const exists = collections.includes("alerts");
  const col = db.getCollection("alerts");
  const existing = exists ? col.getIndexes() : [];
  const legacy = exists ? col.countDocuments({_class: {$exists: true}}) : 0;
  const invalid = exists ? col.countDocuments({$nor: [{$jsonSchema: schema}]}) : 0;
  const duplicates = (field) => exists ? col.aggregate([
    {$match: {organization_id: {$type: "string"}, [field]: {$type: "string"}}},
    {$group: {_id: {org: "$organization_id", value: "$" + field}, count: {$sum: 1}}},
    {$match: {count: {$gt: 1}}}, {$count: "groups"}
  ]).toArray() : [];
  const duplicateCodes = duplicates("codigo");
  const duplicateKeys = duplicates("idempotency_key");
  const conflicts = definitions.filter(d => existing.some(i =>
    (i.name === d.name && (JSON.stringify(i.key) !== JSON.stringify(d.key) || !!i.unique !== !!d.unique ||
      JSON.stringify(i.partialFilterExpression || null) !== JSON.stringify(d.partialFilterExpression || null))) ||
    (i.name !== d.name && JSON.stringify(i.key) === JSON.stringify(d.key) &&
      (!!i.unique !== !!d.unique || JSON.stringify(i.partialFilterExpression || null) !== JSON.stringify(d.partialFilterExpression || null)))));
  const metadata = exists ? db.getCollectionInfos({name: "alerts"})[0] : null;
  const oldValidator = metadata && metadata.options && metadata.options.validator;
  const validatorConflict = oldValidator && Object.keys(oldValidator).length && JSON.stringify(oldValidator) !== JSON.stringify({$jsonSchema: schema});
  printjson({database: db.getName(), collection: "alerts", mode: apply ? "apply" : "dry-run", exists,
    documents: exists ? col.countDocuments({}) : 0, invalidDocuments: invalid, legacyClassDocuments: legacy,
    duplicateCodeGroups: duplicateCodes.length ? duplicateCodes[0].groups : 0,
    duplicateIdempotencyGroups: duplicateKeys.length ? duplicateKeys[0].groups : 0,
    conflictingIndexes: conflicts.map(x => x.name), validatorConflict: !!validatorConflict,
    historicalCollectionPresent: collections.includes("alertas")});
  if (!apply) return;
  if (invalid || legacy || duplicateCodes.length || duplicateKeys.length || conflicts.length || validatorConflict)
    throw new Error("Preflight failed: resolve reported issues before applying; no changes made");
  if (!exists) db.createCollection("alerts", {validator: {$jsonSchema: schema}, validationLevel: "strict", validationAction: "error"});
  else {
    const result = db.runCommand({collMod: "alerts", validator: {$jsonSchema: schema}, validationLevel: "strict", validationAction: "error"});
    if (!result.ok) throw new Error("Could not install schema validator");
  }
  for (const def of definitions) {
    const opts = {name: def.name};
    if (def.unique) opts.unique = true;
    if (def.partialFilterExpression) opts.partialFilterExpression = def.partialFilterExpression;
    col.createIndex(def.key, opts);
  }
  print("Applied alerts schema v1. Verify listCollections and getIndexes before using the service.");
})();
