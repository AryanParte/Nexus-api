CREATE TABLE registry_api (
 id UUID PRIMARY KEY, name VARCHAR(80) NOT NULL UNIQUE, description VARCHAR(2000) NOT NULL,
 owner VARCHAR(120) NOT NULL, revision BIGINT NOT NULL DEFAULT 0 CHECK(revision >= 0), created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE api_line (
 id UUID PRIMARY KEY, api_id UUID NOT NULL REFERENCES registry_api(id), name VARCHAR(40) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','ACTIVE','DEPRECATED','RETIRED')),
 revision BIGINT NOT NULL DEFAULT 0 CHECK(revision >= 0), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(api_id,name)
);
CREATE TABLE spec_revision (
 id UUID PRIMARY KEY, line_id UUID NOT NULL REFERENCES api_line(id), label VARCHAR(80) NOT NULL,
 content BYTEA NOT NULL CHECK(octet_length(content) BETWEEN 1 AND 1048576), sha256 CHAR(64) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(line_id,label), UNIQUE(line_id,sha256)
);
CREATE FUNCTION protect_spec_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Specification revisions are immutable'; END $$;
CREATE TRIGGER immutable_spec BEFORE UPDATE OR DELETE ON spec_revision FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TABLE consumer (
 id UUID PRIMARY KEY, name VARCHAR(80) NOT NULL UNIQUE, owner VARCHAR(120) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE consumer_binding (
 id UUID PRIMARY KEY, consumer_id UUID NOT NULL REFERENCES consumer(id), line_id UUID NOT NULL REFERENCES api_line(id),
 status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','MIGRATING','RETIRED')),
 revision BIGINT NOT NULL DEFAULT 0 CHECK(revision >= 0), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(consumer_id,line_id)
);
CREATE TABLE registry_event (
 id BIGSERIAL PRIMARY KEY, resource_id UUID NOT NULL, action VARCHAR(80) NOT NULL,
 revision BIGINT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX line_api ON api_line(api_id,id);
CREATE INDEX spec_line ON spec_revision(line_id,id);
CREATE INDEX binding_line ON consumer_binding(line_id,id);
