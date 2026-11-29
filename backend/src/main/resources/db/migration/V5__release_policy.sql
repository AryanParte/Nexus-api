ALTER TABLE consumer_binding ADD COLUMN required_contract_id UUID REFERENCES consumer_contract(id);
CREATE TABLE release_decision (
 id UUID PRIMARY KEY, request_hash CHAR(64) NOT NULL, registry_epoch BIGINT NOT NULL,
 decision VARCHAR(8) NOT NULL CHECK(decision IN ('ALLOW','BLOCK')), report JSONB NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE release_attempt (
 id UUID PRIMARY KEY, decision_id UUID NOT NULL REFERENCES release_decision(id), fence BIGINT NOT NULL,
 state VARCHAR(24) NOT NULL CHECK(state IN ('RESERVED','ACTIVATING','SUCCEEDED','CANCELLED','RECOVERY_REQUIRED','RECOVERED')),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE deployment_slot (
 singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK(singleton), registry_epoch BIGINT NOT NULL DEFAULT 0,
 fence BIGINT NOT NULL DEFAULT 0, active_attempt UUID REFERENCES release_attempt(id), reserved_attempt UUID REFERENCES release_attempt(id)
);
INSERT INTO deployment_slot(singleton) VALUES(TRUE);
CREATE TABLE published_revision (
 line_id UUID NOT NULL REFERENCES api_line(id), revision_id UUID NOT NULL REFERENCES spec_revision(id),
 attempt_id UUID NOT NULL REFERENCES release_attempt(id), PRIMARY KEY(line_id,revision_id)
);
CREATE TABLE runner_verification (
 verification_id UUID PRIMARY KEY REFERENCES contract_verification(id), manifest_hash CHAR(64) NOT NULL,
 registry_epoch BIGINT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE release_event (
 sequence BIGSERIAL PRIMARY KEY, attempt_id UUID NOT NULL REFERENCES release_attempt(id),
 action VARCHAR(32) NOT NULL, payload_hash CHAR(64) NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(attempt_id,action)
);
CREATE TRIGGER immutable_decision BEFORE UPDATE OR DELETE ON release_decision FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TRIGGER immutable_publication BEFORE UPDATE OR DELETE ON published_revision FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TRIGGER immutable_runner_evidence BEFORE UPDATE OR DELETE ON runner_verification FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE TRIGGER immutable_release_event BEFORE UPDATE OR DELETE ON release_event FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
CREATE FUNCTION guard_registry_change() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE reservation UUID;
BEGIN
 SELECT reserved_attempt INTO reservation FROM deployment_slot WHERE singleton FOR UPDATE NOWAIT;
 IF reservation IS NOT NULL AND current_setting('nexus.release_internal',true) IS DISTINCT FROM 'true' THEN
  RAISE EXCEPTION 'Registry is frozen during activation or recovery' USING ERRCODE='55000';
 END IF;
 UPDATE deployment_slot SET registry_epoch=registry_epoch+1 WHERE singleton;
 RETURN NEW;
END $$;
CREATE TRIGGER guard_api BEFORE INSERT OR UPDATE ON registry_api FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
CREATE TRIGGER guard_line BEFORE INSERT OR UPDATE ON api_line FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
CREATE TRIGGER guard_spec BEFORE INSERT ON spec_revision FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
CREATE TRIGGER guard_binding BEFORE INSERT OR UPDATE ON consumer_binding FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
CREATE TRIGGER guard_contract BEFORE INSERT ON consumer_contract FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
CREATE TRIGGER guard_publication BEFORE INSERT ON published_revision FOR EACH ROW EXECUTE FUNCTION guard_registry_change();
