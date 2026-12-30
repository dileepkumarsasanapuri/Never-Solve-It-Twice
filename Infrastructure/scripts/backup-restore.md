# PostgreSQL + pgvector Backup & Restore Runbook

## Backup (custom archive format)
```bash
docker exec -t never-solve-it-twice-db \
  pg_dump -U nst_app -d never_solve_it_twice -Fc -f /tmp/nst-backup.dump
docker cp never-solve-it-twice-db:/tmp/nst-backup.dump ./nst-backup-$(date +%Y%m%d).dump
docker exec never-solve-it-twice-db rm -f /tmp/nst-backup.dump
```

## Restore (into a clean database with pgvector enabled)
```bash
docker cp ./nst-backup-YYYYMMDD.dump never-solve-it-twice-db:/tmp/nst-backup.dump
docker exec -t never-solve-it-twice-db \
  createdb -U nst_app never_solve_it_twice_restore
docker exec -t never-solve-it-twice-db \
  psql -U nst_app -d never_solve_it_twice_restore -c "CREATE EXTENSION IF NOT EXISTS vector;"
docker exec -t never-solve-it-twice-db \
  pg_restore -U nst_app -d never_solve_it_twice_restore --clean --if-exists --no-owner /tmp/nst-backup.dump
docker exec never-solve-it-twice-db rm -f /tmp/nst-backup.dump
```

## Post-restore verification
```sql
SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;
SELECT COUNT(*) AS learnings FROM learning_proposals;
SELECT COUNT(*) AS embeddings FROM knowledge_embeddings;
SELECT COUNT(*) AS dead_lettered_outbox FROM outbox_events WHERE dead_lettered_at IS NOT NULL;
SELECT COUNT(*) AS failed_analyses FROM issue_analyses WHERE status = 'FAILED';
SELECT COUNT(*) AS missing_search_vectors FROM learning_proposals WHERE search_vector IS NULL;
```

Expected: all Flyway migrations `success = true`, counts match pre-backup totals, and `missing_search_vectors = 0`.
