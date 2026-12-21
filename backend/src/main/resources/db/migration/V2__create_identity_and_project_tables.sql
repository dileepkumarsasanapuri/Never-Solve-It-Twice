
-- =========================================================
-- V2: Identity, organization and project access
-- =========================================================

-- 1. Users
CREATE TABLE users (
    id UUID PRIMARY KEY,

    email VARCHAR(320) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(120) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    token_version INTEGER NOT NULL DEFAULT 0,

    email_verified_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_users_email_normalized
        CHECK (email = LOWER(BTRIM(email))),

    CONSTRAINT chk_users_email_not_blank
        CHECK (LENGTH(BTRIM(email)) > 0),

    CONSTRAINT chk_users_display_name
        CHECK (LENGTH(BTRIM(display_name)) > 0),

    CONSTRAINT chk_users_status
        CHECK (status IN ('ACTIVE', 'DISABLED')),

    CONSTRAINT chk_users_token_version
        CHECK (token_version >= 0)
);

CREATE UNIQUE INDEX uk_users_email
    ON users (email);


-- 2. Organizations
CREATE TABLE organizations (
    id UUID PRIMARY KEY,

    name VARCHAR(150) NOT NULL,
    slug VARCHAR(100) NOT NULL,

    created_by UUID NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_organizations_name
        CHECK (LENGTH(BTRIM(name)) > 0),

    CONSTRAINT chk_organizations_slug
        CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),

    CONSTRAINT fk_organizations_created_by
        FOREIGN KEY (created_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT uk_organizations_slug
        UNIQUE (slug)
);


-- 3. Organization memberships
CREATE TABLE organization_memberships (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,
    user_id UUID NOT NULL,

    role VARCHAR(30) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_org_memberships_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_org_memberships_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_org_memberships_role
        CHECK (
            role IN (
                'ORG_OWNER',
                'ORG_ADMIN',
                'ORG_MEMBER'
            )
        ),

    CONSTRAINT uk_org_memberships_user_org
        UNIQUE (organization_id, user_id)
);

CREATE INDEX idx_org_memberships_user
    ON organization_memberships (user_id);


-- 4. Projects
CREATE TABLE projects (
    id UUID PRIMARY KEY,

    organization_id UUID NOT NULL,

    name VARCHAR(150) NOT NULL,
    slug VARCHAR(100) NOT NULL,
    description TEXT,

    created_by UUID NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_projects_organization
        FOREIGN KEY (organization_id)
        REFERENCES organizations(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_projects_created_by
        FOREIGN KEY (created_by)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_projects_name
        CHECK (LENGTH(BTRIM(name)) > 0),

    CONSTRAINT chk_projects_slug
        CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),

    CONSTRAINT chk_projects_status
        CHECK (status IN ('ACTIVE', 'ARCHIVED')),

    CONSTRAINT uk_projects_org_slug
        UNIQUE (organization_id, slug),

    CONSTRAINT uk_projects_id_org
        UNIQUE (id, organization_id)
);

CREATE INDEX idx_projects_organization
    ON projects (organization_id);


-- 5. Project memberships
CREATE TABLE project_memberships (
    id UUID PRIMARY KEY,

    project_id UUID NOT NULL,
    user_id UUID NOT NULL,

    role VARCHAR(30) NOT NULL,

    can_review BOOLEAN NOT NULL DEFAULT FALSE,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_project_memberships_project
        FOREIGN KEY (project_id)
        REFERENCES projects(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_project_memberships_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_project_memberships_role
        CHECK (
            role IN (
                'PROJECT_MAINTAINER',
                'PROJECT_CONTRIBUTOR',
                'PROJECT_VIEWER'
            )
        ),

    CONSTRAINT chk_project_memberships_reviewer
        CHECK (
            NOT can_review OR role <> 'PROJECT_VIEWER'
        ),

    CONSTRAINT uk_project_memberships_user_project
        UNIQUE (project_id, user_id)
);

CREATE INDEX idx_project_memberships_user
    ON project_memberships (user_id);

CREATE INDEX idx_project_memberships_project_review
    ON project_memberships (project_id, can_review);
