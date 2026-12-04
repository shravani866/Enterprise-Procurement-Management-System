-- ============================================================================
-- Enterprise Procurement System - Demo Seed Data (Milestone 1)
-- Password for all demo accounts: "Procurement@123" (BCrypt cost 10)
-- ============================================================================

-- 1. Roles
INSERT INTO roles (name, description) VALUES
    ('ADMIN', 'System administrator with full configuration and user management access'),
    ('PROCUREMENT_MANAGER', 'Manages procurement operations, PO issuance, and workflow escalations'),
    ('APPROVER', 'Departmental or financial approver for purchase requisitions'),
    ('REQUESTER', 'Creates and submits purchase requisitions for a department'),
    ('SUPPLIER_MANAGER', 'Onboards, validates, and monitors supplier compliance and performance'),
    ('AUDITOR', 'Read-only access to procurement records, audit logs, and compliance reports');

-- 2. Departments
INSERT INTO departments (code, name, cost_center, annual_budget, active) VALUES
    ('IT', 'Information Technology', 'CC-1001', 500000.00, TRUE),
    ('OPS', 'Operations & Logistics', 'CC-2001', 750000.00, TRUE),
    ('FIN', 'Finance & Administration', 'CC-3001', 250000.00, TRUE),
    ('HR', 'Human Resources', 'CC-4001', 150000.00, TRUE);

-- 3. Demo Users (one per role + extra approver)
-- BCrypt hash for "Procurement@123"
INSERT INTO users (username, email, password_hash, full_name, department_id, active) VALUES
    ('admin', 'admin@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'System Administrator',
        (SELECT id FROM departments WHERE code = 'IT'), TRUE),
    ('proc.manager', 'proc.manager@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'Priya Sharma',
        (SELECT id FROM departments WHERE code = 'OPS'), TRUE),
    ('approver.it', 'approver.it@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'Arjun Mehta',
        (SELECT id FROM departments WHERE code = 'IT'), TRUE),
    ('requester.it', 'requester.it@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'Sneha Patel',
        (SELECT id FROM departments WHERE code = 'IT'), TRUE),
    ('supplier.mgr', 'supplier.mgr@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'Vikram Rao',
        (SELECT id FROM departments WHERE code = 'OPS'), TRUE),
    ('auditor', 'auditor@vidzai-procurement.local', '$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG', 'Kavita Nair',
        (SELECT id FROM departments WHERE code = 'FIN'), TRUE);

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'admin' AND r.name = 'ADMIN';
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'proc.manager' AND r.name = 'PROCUREMENT_MANAGER';
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'approver.it' AND r.name = 'APPROVER';
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'requester.it' AND r.name = 'REQUESTER';
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'supplier.mgr' AND r.name = 'SUPPLIER_MANAGER';
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r WHERE u.username = 'auditor' AND r.name = 'AUDITOR';

-- 4. Procurement Categories
INSERT INTO procurement_categories (code, name, description, active) VALUES
    ('IT_HW', 'IT Hardware & Infrastructure', 'Laptops, servers, networking gear, and peripherals', TRUE),
    ('IT_SW', 'Software & Cloud Subscriptions', 'Enterprise SaaS licenses, cloud compute, and developer tools', TRUE),
    ('OFFICE', 'Office Supplies & Furniture', 'Workstations, stationery, and facility supplies', TRUE),
    ('PRO_SERV', 'Professional & Consulting Services', 'External advisory, audit, and implementation services', TRUE);

-- 5. Suppliers & Compliance Documents
INSERT INTO suppliers (supplier_code, name, tax_id, contact_name, contact_email, contact_phone, address, country, status, rating, on_time_delivery_rate, compliance_verified, compliance_docs_summary) VALUES
    ('SUP-1001', 'Apex Enterprise Tech Pvt Ltd', 'TAX-IN-998811', 'Rohan Kapoor', 'sales@apextech.example.com', '+91-80-40001122', 'Electronic City Phase 1, Bengaluru', 'India', 'ACTIVE', 4.75, 96.50, TRUE, 'ISO-27001, GST Registration, PAN Verified'),
    ('SUP-1002', 'CloudScale Systems Inc', 'TAX-US-445522', 'Elena Vance', 'enterprise@cloudscale.example.com', '+1-415-555-0192', '500 Howard St, San Francisco, CA', 'USA', 'ACTIVE', 4.50, 98.00, TRUE, 'SOC2 Type II, W-9 Verified'),
    ('SUP-1003', 'Metro Workspace Solutions', 'TAX-IN-776633', 'Ananya Verma', 'orders@metroworkspace.example.com', '+91-22-66778899', 'Bandra Kurla Complex, Mumbai', 'India', 'PENDING_VALIDATION', 0.00, 100.00, FALSE, 'GST Registration submitted; awaiting compliance audit');

INSERT INTO supplier_compliance_docs (supplier_id, doc_type, doc_number, document_url, issued_at, expires_at, verified, verified_by_id, notes)
VALUES
    ((SELECT id FROM suppliers WHERE supplier_code = 'SUP-1001'), 'ISO_27001', 'ISO-27001-2025-881', 'https://docs.example.com/sup-1001/iso27001.pdf', DATE '2025-01-15', DATE '2028-01-14', TRUE, (SELECT id FROM users WHERE username = 'supplier.mgr'), 'Annual security compliance verified'),
    ((SELECT id FROM suppliers WHERE supplier_code = 'SUP-1002'), 'SOC2_TYPE_II', 'SOC2-2025-442', 'https://docs.example.com/sup-1002/soc2.pdf', DATE '2025-03-01', DATE '2027-02-28', TRUE, (SELECT id FROM users WHERE username = 'supplier.mgr'), 'Cloud vendor SOC2 attestation verified');

-- 6. Configurable Multi-Level Approval Hierarchy Rules
-- Tier 1: All purchases >= 0 up to 5000 require Level 1 APPROVER
INSERT INTO approval_rules (name, department_id, category_id, min_amount, max_amount, level_order, approver_role, escalation_role, sla_hours, active)
VALUES
    ('Standard Level 1 Approval (Up to 5,000)', NULL, NULL, 0.00, 5000.00, 1, 'APPROVER', 'PROCUREMENT_MANAGER', 24, TRUE),
    ('Mid-Value Level 1 Department Approval (> 5,000)', NULL, NULL, 5000.01, NULL, 1, 'APPROVER', 'PROCUREMENT_MANAGER', 24, TRUE),
    ('Mid-Value Level 2 Procurement Manager Approval (5,000.01 - 25,000)', NULL, NULL, 5000.01, 25000.00, 2, 'PROCUREMENT_MANAGER', 'ADMIN', 48, TRUE),
    ('High-Value Level 2 Procurement Manager Approval (> 25,000)', NULL, NULL, 25000.01, NULL, 2, 'PROCUREMENT_MANAGER', 'ADMIN', 48, TRUE),
    ('High-Value Level 3 Executive Admin Approval (> 25,000)', NULL, NULL, 25000.01, NULL, 3, 'ADMIN', NULL, 72, TRUE);

-- 7. Initial Audit Log Entry
INSERT INTO audit_logs (entity_type, entity_id, action, actor_id, actor_username, ip_address, details)
VALUES ('SYSTEM', NULL, 'CREATE', (SELECT id FROM users WHERE username = 'admin'), 'admin', '127.0.0.1', 'Initial master data seeded via Flyway V2 migration');
