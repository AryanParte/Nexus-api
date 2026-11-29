import { useRef, useState } from "react";
import {
  send,
  exportJson,
  date,
  short,
  type Decision,
  type DecisionSummary,
  type Deployment,
  type Attempt,
  type Surface,
  type Candidate,
  type Revision,
  type AnalysisSummary,
  type VerificationSummary,
  type Line,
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
import { RevisionPicker } from "./Compare";
const explanations: Record<string, string> = {
  STRUCTURAL_EVIDENCE_REQUIRED:
    "A supported baseline is missing a passing compatibility analysis.",
  INVALID_STRUCTURAL_SELECTION:
    "An analysis is failed, duplicated, unrelated, or unsuitable for this candidate.",
  TRUSTED_CONTRACT_EVIDENCE_REQUIRED:
    "Required consumer checks need current trusted evidence for this exact artifact and complete manifest.",
  INVALID_VERIFICATION_SELECTION:
    "Select exactly one complete verification for each line with protected consumers.",
  CONTRACT_NOT_SELECTED:
    "A protected consumer has no required contract selected.",
  NEW_LINE_REQUIRES_CONSUMER:
    "A new version line needs at least one registered consumer contract.",
  OMITTED_SUPPORTED_LINE:
    "A supported line is absent from the complete served manifest.",
  PROTECTED_CONSUMERS:
    "This line still has active or migrating consumers and cannot be retired.",
  UNKNOWN_RESTORE_ARTIFACT:
    "Restore requires a previously successful exact image, configuration, and manifest.",
  RETIRED_LINE: "A retired line cannot be reintroduced.",
  EMPTY_MANIFEST: "Choose a served version line or an eligible retirement.",
};
function SurfaceEditor({
  value,
  onChange,
  index,
}: {
  value: Surface;
  onChange: (v: Surface) => void;
  index: number;
}) {
  const [api, setApi] = useState(""),
    [baseline, setBaseline] = useState("");
  const analyses = useRemote<AnalysisSummary[]>(
      baseline ? `/revisions/${baseline}/analyses` : null,
      0,
      true,
    ),
    checks = useRemote<VerificationSummary[]>(
      value.lineId ? `/lines/${value.lineId}/verifications` : null,
      0,
      true,
    ),
    revisions = useRemote<Revision[]>(
      value.lineId ? `/lines/${value.lineId}/revisions` : null,
      0,
      true,
    );
  function toggle(field: "analysisIds" | "verificationIds", id: string) {
    onChange({
      ...value,
      [field]: value[field].includes(id)
        ? value[field].filter((v) => v !== id)
        : [...value[field], id],
    });
  }
  return (
    <section
      className="surface-editor"
      aria-label={`Served surface ${index + 1}`}
    >
      <div className="two-columns">
        <ApiPicker
          value={api}
          onChange={(v) => {
            setApi(v);
            setBaseline("");
            onChange({
              lineId: "",
              revisionId: "",
              analysisIds: [],
              verificationIds: [],
            });
          }}
        />
        <LinePicker
          apiId={api}
          value={value.lineId}
          onChange={(v) => {
            setBaseline("");
            onChange({
              lineId: v,
              revisionId: "",
              analysisIds: [],
              verificationIds: [],
            });
          }}
        />
      </div>
      <RevisionPicker
        lineId={value.lineId}
        value={value.revisionId}
        onChange={(v) =>
          onChange({
            ...value,
            revisionId: v,
            analysisIds: [],
            verificationIds: [],
          })
        }
        label="Served revision"
      />
      <div className="two-columns">
        <div>
          <h3>Structural evidence</h3>
          <Field label="Analysis baseline">
            <select
              value={baseline}
              onChange={(e) => setBaseline(e.target.value)}
            >
              <option value="">Choose a baseline to find analyses</option>
              {revisions.data?.map((r) => (
                <option value={r.id} key={r.id}>
                  {r.label}
                </option>
              ))}
            </select>
          </Field>
          <Notice error={analyses.error || revisions.error} />
          {analyses.data
            ?.filter((a) => a.candidate_id === value.revisionId)
            .map((a) => (
              <label className="check" key={a.id}>
                <input
                  type="checkbox"
                  checked={value.analysisIds.includes(a.id)}
                  onChange={() => toggle("analysisIds", a.id)}
                />
                <span>
                  {date(a.created_at)} <Badge value={a.decision} />
                </span>
              </label>
            ))}
          <p className="help">
            A draft line needs a self-comparison. Supported lines need every
            published baseline. Select each baseline’s analysis.
          </p>
          <ul className="compact-list">
            {value.analysisIds.map((id) => (
              <li key={id}>
                <a href={"#analysis/" + id}>Analysis {short(id)}</a>
                <button
                  type="button"
                  onClick={() => toggle("analysisIds", id)}
                  aria-label={`Remove analysis ${id}`}
                >
                  Remove
                </button>
              </li>
            ))}
          </ul>
        </div>
        <div>
          <h3>Consumer evidence</h3>
          <Notice error={checks.error} />
          {checks.data?.length === 0 && (
            <p className="help">
              No verifications yet. Run the local provider verifier before
              expecting release eligibility.
            </p>
          )}
          {checks.data?.map((v) => (
            <label className="check" key={v.id}>
              <input
                type="checkbox"
                checked={value.verificationIds.includes(v.id)}
                onChange={() => toggle("verificationIds", v.id)}
              />
              <span>
                <Badge value={v.status} /> {date(v.created_at)}
                <small>
                  Image {short(v.provider_image_id)} ·{" "}
                  <a href={"#verification/" + v.id}>Inspect report</a>
                </small>
              </span>
            </label>
          ))}
          <p className="help">
            The gate verifies trust, exact contract coverage, artifact identity,
            and freshness.
          </p>
        </div>
      </div>
    </section>
  );
}
function DecisionBuilder() {
  const [rows, setRows] = useState([
      {
        key: crypto.randomUUID(),
        surface: {
          lineId: "",
          revisionId: "",
          analysisIds: [],
          verificationIds: [],
        } as Surface,
      },
    ]),
    [retireApi, setRetireApi] = useState(""),
    [retireLine, setRetireLine] = useState(""),
    [retired, setRetired] = useState<string[]>([]);
  const action = useAction(),
    identity = useRef({ signature: "", id: "" });
  return (
    <details className="panel disclosure">
      <summary>Evaluate a release candidate</summary>
      <form
        className="content-panel"
        aria-label="Evaluate a release candidate"
        onSubmit={(e) => {
          e.preventDefault();
          const form = new FormData(e.currentTarget);
          void action.run(async () => {
            const payload = {
              action: String(form.get("action")),
              providerImageId: String(form.get("image")),
              configurationHash: String(form.get("config")),
              surfaces: rows.map((r) => r.surface),
              retireLineIds: retired,
            };
            const signature = JSON.stringify(payload);
            if (identity.current.signature !== signature)
              identity.current = { signature, id: crypto.randomUUID() };
            const d = await send<Decision>("/releases/decisions", {
              ...payload,
              id: identity.current.id,
            });
            location.hash = "decision/" + d.id;
          });
        }}
      >
        <fieldset disabled={action.busy}>
          <p className="help">
            Describe the complete provider: every supported version must remain
            served or be explicitly retired. Evaluating a candidate does not
            deploy it.
          </p>
          <Field label="Release action">
            <select name="action">
              <option value="RELEASE">Release</option>
              <option value="RESTORE">
                Restore a previously successful artifact
              </option>
            </select>
          </Field>
          <Field label="Provider image ID">
            <input
              name="image"
              required
              pattern="sha256:[a-f0-9]{64}"
              placeholder="sha256:…"
              spellCheck={false}
            />
          </Field>
          <Field label="Configuration SHA-256">
            <input
              name="config"
              required
              pattern="[a-f0-9]{64}"
              spellCheck={false}
            />
          </Field>
          <h2>Served versions</h2>
          {rows.map((r, i) => (
            <div key={r.key}>
              <SurfaceEditor
                value={r.surface}
                index={i}
                onChange={(surface) =>
                  setRows(
                    rows.map((item) =>
                      item.key === r.key ? { ...item, surface } : item,
                    ),
                  )
                }
              />
              <button
                type="button"
                onClick={() =>
                  setRows(rows.filter((item) => item.key !== r.key))
                }
              >
                Remove served version
              </button>
            </div>
          ))}
          <button
            type="button"
            disabled={rows.length >= 20}
            onClick={() =>
              setRows([
                ...rows,
                {
                  key: crypto.randomUUID(),
                  surface: {
                    lineId: "",
                    revisionId: "",
                    analysisIds: [],
                    verificationIds: [],
                  },
                },
              ])
            }
          >
            Add served version
          </button>
          <details className="retirement">
            <summary>Explicit version retirements</summary>
            <p className="help">
              Retirement is permanent and blocks while active or migrating
              consumers remain.
            </p>
            <div className="two-columns">
              <ApiPicker
                required={false}
                value={retireApi}
                onChange={(v) => {
                  setRetireApi(v);
                  setRetireLine("");
                }}
              />
              <LinePicker
                required={false}
                apiId={retireApi}
                value={retireLine}
                onChange={setRetireLine}
              />
            </div>
            <button
              type="button"
              disabled={
                !retireLine ||
                retired.includes(retireLine) ||
                retired.length >= 20
              }
              onClick={() => {
                setRetired([...retired, retireLine]);
                setRetireLine("");
              }}
            >
              Add retirement
            </button>
            <ul className="compact-list">
              {retired.map((id) => (
                <li key={id}>
                  <LineName id={id} />
                  <button
                    type="button"
                    onClick={() => setRetired(retired.filter((v) => v !== id))}
                  >
                    Remove retirement
                  </button>
                </li>
              ))}
            </ul>
          </details>
          <button className="primary" type="submit">
            {action.busy ? "Evaluating…" : "Evaluate compatibility gate"}
          </button>
        </fieldset>
        <Notice error={action.error} />
      </form>
    </details>
  );
}
function LineName({ id }: { id: string }) {
  const line = useRemote<Line>(`/lines/${id}`);
  return (
    <span>
      {line.data?.name || short(id)} <small>{short(id)}</small>
    </span>
  );
}
export function Releases() {
  const [tick, setTick] = useState(0);
  const decisions = useRemote<DecisionSummary[]>(
      "/releases/decisions",
      tick,
      true,
    ),
    attempts = useRemote<Attempt[]>("/releases/attempts", tick, true),
    slot = useRemote<Deployment>("/releases/deployment", tick);
  return (
    <>
      <PageTitle
        title="Releases"
        description="Evidence before eligibility. Confirmation before activation."
        action={
          <button onClick={() => setTick(tick + 1)}>Refresh releases</button>
        }
      />
      <Notice error={decisions.error || attempts.error || slot.error} />
      <section className="panel content-panel">
        <div className="section-heading">
          <h2>Local deployment</h2>
          <span className="subtle">One deployment slot</span>
        </div>
        {slot.loading && <Loading />}
        {slot.data && (
          <div className="two-columns">
            <div>
              <p className="eyebrow">CONFIRMED ACTIVE ATTEMPT</p>
              {slot.data.active_attempt ? (
                <a href={"#attempt/" + slot.data.active_attempt}>
                  {slot.data.active_attempt}
                </a>
              ) : (
                <p>No active deployment recorded</p>
              )}
            </div>
            <div>
              <p className="eyebrow">RESERVATION</p>
              {slot.data.reserved_attempt ? (
                <a href={"#attempt/" + slot.data.reserved_attempt}>
                  Inspect reserved attempt
                </a>
              ) : (
                <p>No reservation held</p>
              )}
            </div>
          </div>
        )}
        <p className="help">
          Activation, recovery, and migration completion run through the trusted
          local runner.
        </p>
      </section>
      <DecisionBuilder />
      <section className="panel content-panel">
        <h2>Decision history</h2>
        {decisions.loading && <Loading />}
        {decisions.data?.length === 0 && (
          <Empty>
            No release decisions yet. Evaluate a candidate to see the required
            checks.
          </Empty>
        )}
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Decision</th>
                <th>Action</th>
                <th>Provider artifact</th>
                <th>Recorded</th>
              </tr>
            </thead>
            <tbody>
              {decisions.data?.map((d) => (
                <tr key={d.id}>
                  <td>
                    <a href={"#decision/" + d.id}>
                      <Badge value={d.decision} />
                      <small>{short(d.id)}</small>
                    </a>
                  </td>
                  <td>{d.action}</td>
                  <td>
                    <code title={d.provider_image_id}>
                      {short(d.provider_image_id)}
                    </code>
                  </td>
                  <td>{date(d.created_at)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      <section className="panel content-panel">
        <h2>Deployment attempts</h2>
        {attempts.loading && <Loading />}
        {attempts.data?.length === 0 && (
          <Empty>
            No deployment attempts recorded. A decision alone never activates an
            API.
          </Empty>
        )}
        <ul className="record-list">
          {attempts.data?.map((a) => (
            <li key={a.id}>
              <a href={"#attempt/" + a.id}>
                Attempt {short(a.id)} · {date(a.created_at)}
              </a>
              <Badge value={a.state} />
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
export function DecisionView({ id }: { id: string }) {
  const [tick, setTick] = useState(0);
  const result = useRemote<Decision>(`/releases/decisions/${id}`, tick),
    slot = useRemote<Deployment>("/releases/deployment", tick),
    action = useAction();
  const d = result.data;
  return (
    <>
      <a className="breadcrumb" href="#releases">
        Releases
      </a>
      <PageTitle
        title="Release decision"
        description="The exact candidate, required evidence, and policy outcome."
        action={
          <button onClick={() => setTick(tick + 1)}>Check current state</button>
        }
      />
      <Notice error={result.error || slot.error || action.error} />
      {result.loading && <Loading />}
      {d && (
        <>
          <div
            className={`decision-banner ${d.decision === "ALLOW" ? "" : "blocked"}`}
          >
            <div>
              <Badge value={d.decision} />
              <h2>
                {d.decision === "ALLOW"
                  ? "Candidate was eligible at evaluation"
                  : "Release is blocked"}
              </h2>
              <p>
                {d.decision === "ALLOW"
                  ? "The runner must claim and revalidate this decision before activation."
                  : "Resolve every required check before requesting a new decision."}
              </p>
            </div>
            <button onClick={() => exportJson(`decision-${id}.json`, d)}>
              Export decision JSON
            </button>
          </div>
          <div className="notice" role="status">
            {!slot.data
              ? "Current registry state is not verified."
              : slot.data.registry_epoch !== d.registryEpoch
                ? "Registry changed since this decision. Evidence may be stale; re-evaluate before release."
                : "Registry matches the recorded epoch. The runner must still validate current policy and claim the slot."}
          </div>
          <section className="panel content-panel">
            <h2>Required attention</h2>
            {d.reasons.length === 0 && (
              <p>No blocking reasons were recorded.</p>
            )}
            {d.reasons.map((r, i) => (
              <article className="reason" key={i}>
                <h3>
                  {explanations[r.code] ||
                    r.code.replaceAll("_", " ").toLowerCase()}
                </h3>
                <p>{r.detail}</p>
                <small>{r.code}</small>
              </article>
            ))}
            <button
              disabled={action.busy}
              onClick={() =>
                void action.run(async () => {
                  const next = await send<Decision>("/releases/decisions", {
                    ...d.request,
                    id: crypto.randomUUID(),
                  });
                  location.hash = "decision/" + next.id;
                })
              }
            >
              Re-evaluate same candidate
            </button>
            <p className="help">
              This requests a new decision using the same evidence. Stale
              verifications must be rerun by the local runner.
            </p>
          </section>
          <section className="panel content-panel">
            <h2>Artifact and policy</h2>
            <dl>
              <dt>Action</dt>
              <dd>{d.action}</dd>
              <dt>Image</dt>
              <dd>
                <code>{d.providerImageId}</code>
              </dd>
              <dt>Configuration</dt>
              <dd>
                <code>{d.configurationHash}</code>
              </dd>
              <dt>Policy</dt>
              <dd>{d.policyVersion}</dd>
              <dt>Engine / verifier</dt>
              <dd>
                {d.engineVersion} / {d.verifierVersion}
              </dd>
              <dt>Registry epoch</dt>
              <dd>{d.registryEpoch}</dd>
            </dl>
            <h2>Complete served manifest</h2>
            {d.request.surfaces.map((s) => (
              <article className="manifest" key={s.lineId}>
                <h3>
                  <LineName id={s.lineId} />
                </h3>
                <p>
                  Specification revision <code>{s.revisionId}</code>
                </p>
                <div className="button-row">
                  {s.analysisIds.map((a) => (
                    <a key={a} href={"#analysis/" + a}>
                      Analysis {short(a)}
                    </a>
                  ))}
                  {s.verificationIds.map((v) => (
                    <a key={v} href={"#verification/" + v}>
                      Verification {short(v)}
                    </a>
                  ))}
                </div>
                {!s.analysisIds.length && (
                  <p>No structural evidence selected.</p>
                )}
                {!s.verificationIds.length && (
                  <p>No consumer verification selected.</p>
                )}
              </article>
            ))}
            {d.request.retireLineIds.length > 0 && (
              <>
                <h3>Requested retirements</h3>
                {d.request.retireLineIds.map((l) => (
                  <p key={l}>
                    <LineName id={l} />
                  </p>
                ))}
              </>
            )}
            <details>
              <summary>Required-check snapshot</summary>
              <pre>{JSON.stringify(d.requiredChecks, null, 2)}</pre>
            </details>
          </section>
        </>
      )}
    </>
  );
}
export function AttemptView({ id }: { id: string }) {
  const [tick, setTick] = useState(0);
  const attempt = useRemote<Attempt>(`/releases/attempts/${id}`, tick),
    events = useRemote<{ action: string; created_at: string }[]>(
      `/releases/attempts/${id}/events`,
      tick,
    );
  return (
    <>
      <a href="#releases" className="breadcrumb">
        Releases
      </a>
      <PageTitle
        title="Deployment attempt"
        description="Durable state and transition history from the trusted local runner."
        action={
          <button onClick={() => setTick(tick + 1)}>Refresh attempt</button>
        }
      />
      <Notice error={attempt.error || events.error} />
      {attempt.loading && <Loading />}
      {attempt.data && (
        <section className="panel content-panel">
          <Badge value={attempt.data.state} />
          <dl>
            <dt>Attempt</dt>
            <dd>
              <code>{id}</code>
            </dd>
            <dt>Fence</dt>
            <dd>{attempt.data.fence}</dd>
            <dt>Decision</dt>
            <dd>
              <a href={"#decision/" + attempt.data.decision_id}>
                Inspect release decision
              </a>
            </dd>
          </dl>
          {["ACTIVATING", "RECOVERY_REQUIRED"].includes(attempt.data.state) && (
            <p className="notice">
              This attempt requires completion or explicit recovery by the local
              runner. Its reservation does not expire automatically.
            </p>
          )}
          <h2>Transition journal</h2>
          <ol className="timeline">
            {events.data?.map((e) => (
              <li key={e.action}>
                <strong>{e.action}</strong>
                <span>{date(e.created_at)}</span>
              </li>
            ))}
          </ol>
          <button
            onClick={() =>
              exportJson(`attempt-${id}.json`, {
                attempt: attempt.data,
                events: events.data,
              })
            }
          >
            Export attempt JSON
          </button>
        </section>
      )}
    </>
  );
}
