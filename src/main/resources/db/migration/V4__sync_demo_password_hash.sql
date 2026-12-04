-- ============================================================================
-- Milestone 4: Synchronize BCrypt (cost 10) password hashes for seeded
-- development/test accounts without storing plain-text credentials.
-- Compatible with PostgreSQL 16+ and H2 (MODE=PostgreSQL).
-- ============================================================================

UPDATE users
SET password_hash = '$2a$10$TzGnm5USLs4.Dgy4IjISXez0m7i5xbE8WGhoLzNYcg2ghNgWkOkJC'
WHERE username IN ('admin', 'proc.manager', 'approver.it', 'requester.it', 'supplier.mgr', 'auditor')
  AND password_hash = '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG';
