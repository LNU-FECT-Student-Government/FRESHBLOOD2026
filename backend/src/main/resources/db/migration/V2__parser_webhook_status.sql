UPDATE source_sync_state
SET message = 'Waiting for parser webhook'
WHERE id = 1 AND status = 'NOT_CONFIGURED'
  AND message = 'Parser adapter is not configured yet';
