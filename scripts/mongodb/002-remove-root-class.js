/* Remove only root _class in db_alerts.alerts. Preview unless both explicit flags are true. */
(function () {
  'use strict';
  if (db.getName() !== 'db_alerts') throw new Error('Expected db_alerts; no changes made');
  const apply = typeof APPLY_REMOVE_CLASS !== 'undefined' && APPLY_REMOVE_CLASS === true;
  const confirmed = typeof BACKUP_CONFIRMED !== 'undefined' && BACKUP_CONFIRMED === true;
  const exists = db.getCollectionNames().includes('alerts');
  const count = exists ? db.getCollection('alerts').countDocuments({_class: {$exists: true}}) : 0;
  printjson({database: db.getName(), collection: 'alerts', documentsWithRootClass: count, mode: apply ? 'apply' : 'dry-run'});
  if (!apply) return;
  if (!confirmed) throw new Error('Confirm a verified backup before removing _class');
  if (count) {
    const result = db.getCollection('alerts').updateMany({_class: {$exists: true}}, {$unset: {_class: ''}});
    printjson({matched: result.matchedCount, modified: result.modifiedCount});
  }
})();
