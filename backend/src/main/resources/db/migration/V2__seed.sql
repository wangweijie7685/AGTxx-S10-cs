-- S10 演示种子：1 管理员 / 2 主管 / 3 客服 / 3 客户，口令 Test@123（管理员 Admin@123）
INSERT INTO sys_user (id, username, password_hash, display_name, roles, tenant_id, enabled) VALUES
 (1, 'admin1',  '$2a$10$HTmKbTOVQCBrNwzdfBvKFeI46s6FNkckibjcSADhUdh6MTb/yjBtO', '值班管理员', 'ADMIN', NULL, 1),
 (2, 'sup1',    '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '主管甲',     'SUPERVISOR', NULL, 1),
 (3, 'agent01', '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客服小周',   'AGENT', NULL, 1),
 (4, 'agent02', '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客服小吴',   'AGENT', NULL, 1),
 (5, 'agent03', '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客服小郑',   'AGENT', NULL, 1),
 (6, 'cust01',  '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客户张先生', 'CUSTOMER', NULL, 1),
 (7, 'cust02',  '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客户李女士', 'CUSTOMER', NULL, 1),
 (8, 'cust03',  '$2a$10$fthWzeUKvSQ8CkX9NCTi.OGHrj6IiLzHwz0pZ2w63eAXXbrg.xA3y', '客户王先生', 'CUSTOMER', NULL, 1);

INSERT INTO chat_session (id, customer_id, guest_name, skill_group, status, assigned_agent_id, created_at, updated_at, closed_at) VALUES
 (1001, 6, NULL, 'AFTER_SALE', 'ACTIVE', 3, '2026-12-25 20:00:00', '2026-12-25 20:02:00', NULL),
 (1002, 7, NULL, 'AFTER_SALE', 'WAITING',  NULL, '2026-12-25 20:05:00', '2026-12-25 20:05:00', NULL),
 (1003, 8, NULL, 'TECH',      'WAITING',  NULL, '2026-12-25 20:06:00', '2026-12-25 20:06:00', NULL);

INSERT INTO chat_participant (session_id, party_type, party_id) VALUES
 (1001, 'CUSTOMER', 6), (1001, 'AGENT', 3),
 (1002, 'CUSTOMER', 7), (1003, 'CUSTOMER', 8);

INSERT INTO chat_message (session_id, seq, sender_type, sender_id, sender_name, content, content_type, created_at) VALUES
 (1001, 1, 'CUSTOMER', 6, '客户张先生', '你好，我想问下订单 A20261225 的退款进度', 'TEXT', '2026-12-25 20:00:10'),
 (1001, 2, 'AGENT',    3, '客服小周',   '您好，正在为您核实，请稍等', 'TEXT', '2026-12-25 20:00:40'),
 (1001, 3, 'CUSTOMER', 6, '客户张先生', '手机号 13800000000，麻烦回电', 'TEXT', '2026-12-25 20:01:05'),
 (1002, 1, 'CUSTOMER', 7, '客户李女士', '上次买的耳机坏了，可以补发吗？', 'TEXT', '2026-12-25 20:05:10'),
 (1002, 2, 'CUSTOMER', 7, '客户李女士', '收货地址：沈阳市浑南区…', 'TEXT', '2026-12-25 20:05:30'),
 (1003, 1, 'CUSTOMER', 8, '客户王先生', '客户端登录提示证书错误，怎么处理？', 'TEXT', '2026-12-25 20:06:20');

INSERT INTO ticket (id, session_id, title, summary, status, assignee_id, created_by, created_at, updated_at, sla_due_at) VALUES
 (5001, 1001, '退款进度查询', '客户咨询订单 A20261225 退款进度，已核对支付流水。', 'PROCESSING', 3, 3, '2026-12-25 20:02:00', '2026-12-25 20:03:00', '2026-12-26 20:02:00');
