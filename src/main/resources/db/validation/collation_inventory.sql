-- Read-only. Select the intended schema first. Use mysql -NB, without headers.
SELECT 'schema', DATABASE(), @@collation_database, @@collation_server, VERSION();
SELECT 'migration', version, script, COALESCE(checksum, 'baseline'), success
FROM flyway_schema_history ORDER BY installed_rank;
SELECT 'table', table_name, table_collation
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
ORDER BY table_name;
SELECT 'column', c.table_name, c.column_name, c.collation_name, c.column_type
FROM information_schema.columns c
JOIN information_schema.tables t USING (table_schema, table_name)
WHERE c.table_schema = DATABASE() AND t.table_type = 'BASE TABLE' AND c.collation_name IS NOT NULL
ORDER BY c.table_name, c.column_name;
SELECT 'unique', s.table_name, s.column_name, s.index_name
FROM information_schema.statistics s
JOIN information_schema.columns c USING (table_schema, table_name, column_name)
WHERE s.table_schema = DATABASE() AND s.non_unique = 0 AND c.collation_name IS NOT NULL
ORDER BY s.table_name, s.index_name, s.seq_in_index;
SELECT 'reference', k.table_name, k.column_name, k.referenced_table_name, k.referenced_column_name
FROM information_schema.key_column_usage k
JOIN information_schema.columns c USING (table_schema, table_name, column_name)
WHERE k.table_schema = DATABASE() AND k.referenced_table_schema = DATABASE()
  AND c.collation_name IS NOT NULL
ORDER BY k.table_name, k.constraint_name, k.ordinal_position;
SELECT 'end', DATABASE();
