import { useState } from "react";
import {
  send,
  exportJson,
  date,
  type Revision,
  type Analysis,
  type AnalysisSummary,
} from "./management";
import {
  useRemote,
  useAction,
  PageTitle,
  Field,
  Notice,
  Empty,
  Loading,
  Badge,
  ApiPicker,
  LinePicker,
} from "./ui";
export function RevisionPicker({
  lineId,
  value,
  onChange,
  label,
}: {
  lineId: string;
  value: string;
  onChange: (v: string) => void;
  label: string;
}) {
  const list = useRemote<Revision[]>(
    lineId ? `/lines/${lineId}/revisions` : null,
    0,
    true,
  );
  return (
    <>
      <Field label={label}>
        <select
          required
          value={value}
          disabled={!lineId || list.loading}
          onChange={(e) => onChange(e.target.value)}
        >
          <option value="">Choose a revision</option>
          {list.data?.map((r) => (
            <option key={r.id} value={r.id}>
              {r.label} · {r.sha256.slice(0, 8)}
            </option>
          ))}
        </select>
      </Field>
      <Notice error={list.error} />
    </>
  );
}
export function Compare() {
  const [api, setApi] = useState(""),
    [baseLine, setBaseLine] = useState(""),
    [nextLine, setNextLine] = useState(""),
    [baseline, setBaseline] = useState(""),
    [candidate, setCandidate] = useState("");
  const action = useAction(),
    history = useRemote<AnalysisSummary[]>(
      baseline ? `/revisions/${baseline}/analyses` : null,
      0,
      true,
    );
  return (
    <>
      <PageTitle
        title="Compatibility"
        description="Understand what changed before downstream applications find out."
      />
      <form
        className="panel content-panel"
        aria-label="Compare specifications"
        onSubmit={(e) => {
          e.preventDefault();
          void action.run(async () => {
            const result = await send<Analysis>("/analyses", {
              baselineRevisionId: baseline,
              candidateRevisionId: candidate,
            });
            location.hash = "analysis/" + result.id;
          });
        }}
      >
        <fieldset disabled={action.busy}>
          <ApiPicker
            value={api}
            onChange={(v) => {
              setApi(v);
              setBaseLine("");
              setNextLine("");
              setBaseline("");
              setCandidate("");
            }}
          />
          <div className="two-columns">
            <div>
              <h2>Baseline</h2>
              <LinePicker
                apiId={api}
                value={baseLine}
                onChange={(v) => {
                  setBaseLine(v);
                  setBaseline("");
                }}
                label="Baseline version line"
              />
              <RevisionPicker
                lineId={baseLine}
                value={baseline}
                onChange={setBaseline}
                label="Baseline revision"
              />
            </div>
            <div>
              <h2>Proposed change</h2>
              <LinePicker
                apiId={api}
                value={nextLine}
                onChange={(v) => {
                  setNextLine(v);
                  setCandidate("");
                }}
                label="Candidate version line"
              />
              <RevisionPicker
                lineId={nextLine}
                value={candidate}
                onChange={setCandidate}
                label="Candidate revision"
              />
            </div>
          </div>
          <p className="help">
            Comparing different version lines provides migration guidance. It
            does not authorize replacing a supported version.
          </p>
          <button
            className="primary"
            disabled={!baseline || !candidate || action.busy}
          >
            {action.busy ? "Analyzing…" : "Compare specifications"}
          </button>
        </fieldset>
        <Notice error={action.error} />
      </form>
      {baseline && (
        <section className="panel content-panel">
          <h2>Previous comparisons from this baseline</h2>
          <Notice error={history.error} />
          {history.loading && <Loading />}
          {history.data?.length === 0 && <Empty>No comparisons yet.</Empty>}
          <ul className="record-list">
            {history.data?.map((a) => (
              <li key={a.id}>
                <a href={"#analysis/" + a.id}>
                  Comparison · {date(a.created_at)}
                </a>
                <Badge value={a.decision} />
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
export function AnalysisView({ id }: { id: string }) {
  const [tick, setTick] = useState(0),
    [filter, setFilter] = useState("all");
  const result = useRemote<Analysis>(`/analyses/${id}/report`, tick);
  const report = result.data;
  return (
    <>
      <a className="breadcrumb" href="#compare">
        Compatibility
      </a>
      <PageTitle
        title="Compatibility report"
        description="Structural findings, downstream impact, and migration guidance."
        action={
          <button onClick={() => setTick(tick + 1)}>Refresh report</button>
        }
      />
      <Notice error={result.error} />
      {result.loading && <Loading />}
      {report && (
        <>
          <div
            className={`decision-banner ${report.structuralDecision === "ALLOW" && report.status === "COMPLETE" ? "" : "blocked"}`}
          >
            <div>
              <Badge value={report.structuralDecision} />
              <h2>
                {report.structuralDecision === "BLOCK"
                  ? "Breaking changes detected"
                  : report.structuralDecision === "ALLOW"
                    ? "No policy-blocking structural changes"
                    : "Analysis needs attention"}
              </h2>
              <p>{report.message}</p>
              <p>
                Structural results are one required check. Consumer verification
                and a release decision are still required.
              </p>
            </div>
            <button onClick={() => exportJson(`analysis-${id}.json`, report)}>
              Export report JSON
            </button>
          </div>
          <div className="meta-strip">
            <span>
              Comparison{" "}
              <strong>{report.comparisonKind.replaceAll("_", " ")}</strong>
            </span>
            <span>Completed {date(report.completedAt)}</span>
            <span>Engine {report.engineVersion}</span>
          </div>
          <section className="panel content-panel">
            <div className="section-heading">
              <h2>
                Findings <span className="count">{report.findings.length}</span>
              </h2>
              <div className="segmented" aria-label="Finding filters">
                {[
                  ["all", "All findings"],
                  ["blocking", "Blocking"],
                  ["info", "Informational"],
                ].map(([v, label]) => (
                  <button
                    key={v}
                    aria-pressed={filter === v}
                    onClick={() => setFilter(v)}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
            {report.findings
              .filter(
                (f) =>
                  filter === "all" ||
                  (filter === "blocking" ? f.blocking : !f.blocking),
              )
              .map((f, i) => (
                <article className="finding" key={f.ruleId + i}>
                  <div className="section-heading">
                    <code>
                      {f.method.toUpperCase()} {f.path}
                    </code>
                    <Badge value={f.blocking ? "BLOCK" : "INFO"} />
                  </div>
                  <h3>{f.message}</h3>
                  <p className="guidance">
                    <strong>Migration guidance</strong>
                    {f.guidance}
                  </p>
                  <small>
                    {f.ruleId} · {f.severity}
                  </small>
                </article>
              ))}
            {!report.findings.some(
              (f) =>
                filter === "all" ||
                (filter === "blocking" ? f.blocking : !f.blocking),
            ) && <Empty>No findings in this category.</Empty>}
          </section>
          <section className="panel content-panel">
            <h2>Downstream impact</h2>
            <p className="help">
              Registered consumer snapshot at {date(report.consumerSnapshotAt)}.
              Potential impact is not a contract test result.
            </p>
            {report.consumers.length === 0 && (
              <Empty>
                No protected consumers were registered on the baseline line at
                analysis time.
              </Empty>
            )}
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>Consumer</th>
                    <th>Binding</th>
                    <th>Assessment</th>
                    <th>Contract verification</th>
                  </tr>
                </thead>
                <tbody>
                  {report.consumers.map((c) => (
                    <tr key={c.binding_id}>
                      <td>{c.consumer_name}</td>
                      <td>
                        <Badge value={c.status} />
                      </td>
                      <td>{c.assessment.replaceAll("_", " ").toLowerCase()}</td>
                      <td>
                        {c.contractVerification
                          .replaceAll("_", " ")
                          .toLowerCase()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
          <section className="panel content-panel">
            <h2>Next steps</h2>
            <p>
              Preserve existing expectations within a supported version, or
              introduce a new version alongside it. Run the required consumer
              checks against the exact provider artifact before evaluating a
              release.
            </p>
            <div className="button-row">
              <a href="#consumers">Review consumers</a>
              <a href="#releases">Review release evidence</a>
              <a href={`/api/v1/analyses/${id}/raw`} download>
                Download native findings
              </a>
            </div>
            <details>
              <summary>Immutable inputs and policy</summary>
              <dl>
                <dt>Baseline</dt>
                <dd>
                  <code>{report.baselineRevisionId}</code>
                </dd>
                <dt>Baseline SHA-256</dt>
                <dd>
                  <code>{report.baselineHash}</code>
                </dd>
                <dt>Candidate</dt>
                <dd>
                  <code>{report.candidateRevisionId}</code>
                </dd>
                <dt>Candidate SHA-256</dt>
                <dd>
                  <code>{report.candidateHash}</code>
                </dd>
                <dt>Policy</dt>
                <dd>{report.policyVersion}</dd>
              </dl>
            </details>
          </section>
        </>
      )}
    </>
  );
}
