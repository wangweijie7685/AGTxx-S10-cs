-- S10 在线客服与工单系统 · 初始化表结构（MySQL 5.7/8.0 通用，utf8mb4_general_ci）
CREATE TABLE IF NOT EXISTS sys_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(100) NOT NULL DEFAULT '',
    roles         VARCHAR(255) NOT NULL DEFAULT '',
    tenant_id     BIGINT       NULL,
    enabled       TINYINT(1)   NOT NULL DEFAULT 1,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- 会话：GUEST 匿名访客 / CUSTOMER 登录客户 发起；AGENT 接待；SUPERVISOR 只读
CREATE TABLE IF NOT EXISTS chat_session (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    customer_id       BIGINT      NULL,
    guest_name        VARCHAR(64) NULL,
    skill_group       VARCHAR(32) NOT NULL DEFAULT 'PRE_SALE',
    status            VARCHAR(16) NOT NULL DEFAULT 'WAITING',  -- WAITING/ASSIGNED/ACTIVE/CLOSED
    assigned_agent_id BIGINT      NULL,
    created_at        TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at         TIMESTAMP   NULL,
    PRIMARY KEY (id),
    KEY idx_session_customer (customer_id),
    KEY idx_session_agent (assigned_agent_id),
    KEY idx_session_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- 会话参与者：归属判定的唯一依据（服务端反查，不信任前端传参）
CREATE TABLE IF NOT EXISTS chat_participant (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  BIGINT      NOT NULL,
    party_type  VARCHAR(16) NOT NULL,  -- CUSTOMER/GUEST/AGENT
    party_id    BIGINT      NOT NULL,  -- 登录用户 id；GUEST 为匿名访客序号
    joined_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_participant (session_id, party_type, party_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- 消息：seq 会话内单调递增；时间一律服务端时间
CREATE TABLE IF NOT EXISTS chat_message (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    session_id   BIGINT       NOT NULL,
    seq          INT          NOT NULL,
    sender_type  VARCHAR(16)  NOT NULL,  -- GUEST/CUSTOMER/AGENT/SYSTEM
    sender_id    BIGINT       NULL,
    sender_name  VARCHAR(100) NOT NULL DEFAULT '',
    content      TEXT         NOT NULL,
    content_type VARCHAR(16)  NOT NULL DEFAULT 'TEXT',  -- TEXT/RICH/FILE
    trace_id     VARCHAR(64)  NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_msg_session_seq (session_id, seq)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- 匿名访客凭据：v1.0 仅存可预测的 Base64(sessionId:ts)；v1.1 存 128 位随机 token 的 SHA-256 并绑定会话
CREATE TABLE IF NOT EXISTS guest_token (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  BIGINT      NOT NULL,
    token_hash  VARCHAR(128) NOT NULL,
    issued_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expire_at   TIMESTAMP   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_guest_token_hash (token_hash),
    KEY idx_guest_token_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS attachment (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    session_id     BIGINT       NOT NULL,
    uploader_type  VARCHAR(16)  NOT NULL,
    uploader_id    BIGINT       NULL,
    original_name  VARCHAR(255) NOT NULL,
    stored_path    VARCHAR(500) NOT NULL,
    public_url     VARCHAR(500) NULL,
    content_type   VARCHAR(128) NOT NULL DEFAULT 'application/octet-stream',
    size_bytes     BIGINT       NOT NULL DEFAULT 0,
    created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_attachment_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS ticket (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    session_id   BIGINT       NOT NULL,
    title        VARCHAR(200) NOT NULL,
    summary      VARCHAR(1000) NOT NULL DEFAULT '',
    status       VARCHAR(16)  NOT NULL DEFAULT 'OPEN',  -- OPEN/PROCESSING/RESOLVED/CLOSED
    assignee_id  BIGINT       NULL,
    created_by   BIGINT       NULL,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sla_due_at   TIMESTAMP    NULL,
    PRIMARY KEY (id),
    KEY idx_ticket_session (session_id),
    KEY idx_ticket_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS satisfaction (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    session_id  BIGINT      NOT NULL,
    score       INT         NOT NULL,
    comment     VARCHAR(500) NULL,
    created_by  VARCHAR(64) NOT NULL,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_satisfaction_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE IF NOT EXISTS cs_audit (
    id       BIGINT       NOT NULL AUTO_INCREMENT,
    trace_id VARCHAR(64)  NULL,
    channel  VARCHAR(16)  NOT NULL,  -- HTTP/STOMP
    actor    VARCHAR(64)  NOT NULL,
    action   VARCHAR(64)  NOT NULL,
    path     VARCHAR(255) NOT NULL,
    result   VARCHAR(32)  NOT NULL,
    detail   VARCHAR(500) NULL,
    ts       BIGINT       NOT NULL,
    PRIMARY KEY (id),
    KEY idx_audit_trace (trace_id),
    KEY idx_audit_action (action)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
