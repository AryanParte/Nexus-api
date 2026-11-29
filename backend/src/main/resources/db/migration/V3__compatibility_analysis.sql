CREATE TABLE compatibility_analysis (
 id UUID PRIMARY KEY,
 baseline_id UUID NOT NULL REFERENCES spec_revision(id),
 candidate_id UUID NOT NULL REFERENCES spec_revision(id),
 status VARCHAR(16) NOT NULL CHECK(status IN ('COMPLETE','INVALID','UNSUPPORTED','ERROR')),
 decision VARCHAR(8) NOT NULL CHECK(decision IN ('ALLOW','BLOCK','ERROR')),
 report JSONB NOT NULL,
 raw_changelog TEXT,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 CHECK ((status = 'COMPLETE' AND decision IN ('ALLOW','BLOCK') AND raw_changelog IS NOT NULL)
     OR (status <> 'COMPLETE' AND decision = 'ERROR' AND raw_changelog IS NULL))
);
CREATE INDEX analysis_baseline ON compatibility_analysis(baseline_id,created_at,id);
CREATE INDEX analysis_candidate ON compatibility_analysis(candidate_id,created_at,id);
CREATE TRIGGER immutable_analysis BEFORE UPDATE OR DELETE ON compatibility_analysis
 FOR EACH ROW EXECUTE FUNCTION protect_spec_revision();
