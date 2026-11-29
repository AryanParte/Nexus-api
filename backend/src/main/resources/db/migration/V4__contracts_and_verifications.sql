CREATE TABLE consumer_contract (
 id UUID PRIMARY KEY, binding_id UUID NOT NULL REFERENCES consumer_binding(id), consumer_build CHAR(64) NOT NULL,
 provider_name VARCHAR(120) NOT NULL, consumer_name VARCHAR(80) NOT NULL,
 content BYTEA NOT NULL CHECK(octet_length(content) BETWEEN 1 AND 1048576), sha256 CHAR(64) NOT NULL,
 interaction_count INTEGER NOT NULL CHECK(interaction_count BETWEEN 1 AND 100),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(binding_id,consumer_build), UNIQUE(binding_id,sha256,consumer_build)
);
CREATE TRIGGER immutable_contract BEFORE UPDATE OR DELETE ON consumer_contract FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TABLE contract_verification (
 id UUID PRIMARY KEY, line_id UUID NOT NULL REFERENCES api_line(id), provider_image_id VARCHAR(71) NOT NULL,
 configuration_hash CHAR(64) NOT NULL, status VARCHAR(8) NOT NULL CHECK(status IN ('PASS','FAIL')),
 report JSONB NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE verification_contract (
 verification_id UUID NOT NULL REFERENCES contract_verification(id), contract_id UUID NOT NULL REFERENCES consumer_contract(id),
 PRIMARY KEY(verification_id,contract_id)
);
CREATE TRIGGER immutable_verification BEFORE UPDATE OR DELETE ON contract_verification FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TRIGGER immutable_verification_selection BEFORE UPDATE OR DELETE ON verification_contract FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE INDEX contract_binding ON consumer_contract(binding_id,id);
CREATE INDEX verification_line ON contract_verification(line_id,created_at,id);
