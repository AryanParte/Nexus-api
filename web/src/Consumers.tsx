import { useState } from "react";
import {
  send,
  exportJson,
  date,
  short,
  type Consumer,
  type Binding,
  type Contract,
  type VerificationSummary,
  type Verification,
} from "./management";
import {
  useRemote,
  useAction,
  PageTitle,
  Field,
  Form,
  Notice,
  Empty,
  Loading,
  Badge,
  ApiPicker,
  LinePicker,
  DocumentInput,
  text,
} from "./ui";
export function Consumers() {
  const [tick, setTick] = useState(0),
    [api, setApi] = useState(""),
    [line, setLine] = useState(""),
    [selected, setSelected] = useState("");
  const consumers = useRemote<Consumer[]>("/consumers", tick, true),
    bindings = useRemote<Binding[]>(
      line ? `/lines/${line}/bindings` : null,
      tick,
      true,
    ),
    checks = useRemote<VerificationSummary[]>(
      line ? `/lines/${line}/verifications` : null,
      tick,
      true,
    ),
    create = useAction(),
    bind = useAction();
  const refresh = () => setTick(tick + 1);
  return (
    <>
      <PageTitle
        title="Consumers"
        description="Protect the applications that depend on each API version."
        action={<button onClick={refresh}>Refresh consumers</button>}
      />
      <div className="split-layout">
        <section className="panel content-panel">
          <h2>Consumer directory</h2>
          <Notice error={consumers.error} />
          {consumers.loading && <Loading />}
          {consumers.data?.length === 0 && (
            <Empty>
              Register an application, then bind it to the API version it
              consumes.
            </Empty>
          )}
          <ul className="record-list">
            {consumers.data?.map((c) => (
              <li key={c.id}>
                <div>
                  <strong>{c.name}</strong>
                  <small>Owner · {c.owner}</small>
                </div>
              </li>
            ))}
          </ul>
        </section>
        <Form
          title="Register a consumer"
          submit="Register consumer"
          {...create}
          onSubmit={(data) =>
            create.run(async () => {
              await send("/consumers", {
                name: text(data, "name"),
                owner: text(data, "owner"),
              });
              refresh();
            })
          }
        >
          <Field label="Consumer name">
            <input
              name="name"
              required
              pattern="[a-z](?:[a-z0-9]|-){0,79}"
              maxLength={80}
              placeholder="invoice-worker"
            />
          </Field>
          <Field label="Consumer owner">
            <input
              name="owner"
              required
              maxLength={120}
              placeholder="finance"
            />
          </Field>
        </Form>
      </div>
      <section className="panel content-panel">
        <h2>Version dependencies</h2>
        <div className="two-columns">
          <ApiPicker
            value={api}
            onChange={(v) => {
              setApi(v);
              setLine("");
              setSelected("");
            }}
          />
          <LinePicker
            apiId={api}
            value={line}
            onChange={(v) => {
              setLine(v);
              setSelected("");
            }}
            tick={tick}
          />
        </div>
        <p className="help">
          Active and migrating bindings both remain protected. Registration is
          declared adoption, not measured traffic.
        </p>
        <Notice error={bindings.error} />
        {bindings.loading && <Loading />}
        {line && bindings.data?.length === 0 && (
          <Empty>No consumers bound to this version yet.</Empty>
        )}
        <ul className="record-list">
          {bindings.data?.map((b) => (
            <li key={b.id}>
              <button
                className="text-button"
                aria-pressed={selected === b.id}
                onClick={() => setSelected(b.id)}
              >
                {consumers.data?.find((c) => c.id === b.consumer_id)?.name ||
                  short(b.consumer_id)}
              </button>
              <div className="button-row">
                <Badge value={b.status} />
                <span className="subtle">
                  {b.status === "RETIRED" && b.required_contract_id
                    ? "Historical contract"
                    : b.required_contract_id
                      ? "Contract protected"
                      : "Contract not selected"}
                </span>
              </div>
            </li>
          ))}
        </ul>
        {line && (
          <Form
            title="Bind a consumer"
            submit="Add binding"
            {...bind}
            onSubmit={(data) =>
              bind.run(async () => {
                const b = await send<Binding>("/bindings", {
                  lineId: line,
                  consumerId: text(data, "consumer"),
                });
                setSelected(b.id);
                refresh();
              })
            }
          >
            <Field label="Consumer to bind">
              <select name="consumer" required>
                <option value="">Choose a consumer</option>
                {consumers.data?.map((c) => (
                  <option value={c.id} key={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </Field>
          </Form>
        )}
      </section>
      {selected && (
        <BindingView
          key={selected + ":" + tick}
          id={selected}
          refresh={refresh}
        />
      )}
      {line && (
        <section className="panel content-panel">
          <h2>Provider verification history</h2>
          <p className="help">
            Pact results describe the tested contracts and artifact. The release
            gate separately requires trusted, current, complete evidence.
          </p>
          <Notice error={checks.error} />
          {checks.loading && <Loading />}
          {checks.data?.length === 0 && (
            <Empty>No provider verifications recorded for this line.</Empty>
          )}
          <ul className="record-list">
            {checks.data?.map((v) => (
              <li key={v.id}>
                <a href={"#verification/" + v.id}>
                  Verification · {date(v.created_at)}
                </a>
                <Badge value={v.status} />
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  );
}
function BindingView({ id, refresh }: { id: string; refresh: () => void }) {
  const binding = useRemote<Binding>(`/bindings/${id}`),
    contracts = useRemote<Contract[]>(`/bindings/${id}/contracts`, 0, true);
  const [pact, setPact] = useState("");
  const register = useAction(),
    pin = useAction(),
    migrate = useAction();
  const b = binding.data;
  return (
    <section className="panel content-panel">
      <h2>Consumer expectations</h2>
      <Notice error={binding.error || contracts.error} />
      {binding.loading && <Loading />}
      {b && (
        <>
          <div className="meta-strip">
            <Badge value={b.status} />
            <span>Binding revision {b.revision}</span>
            <code>{b.id}</code>
          </div>
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Contract</th>
                  <th>Build</th>
                  <th>Interactions</th>
                  <th>Expectation</th>
                </tr>
              </thead>
              <tbody>
                {contracts.data?.map((c) => (
                  <tr key={c.id}>
                    <td>
                      {c.consumer_name}
                      <small>{short(c.id)}</small>
                      <a href={`/api/v1/contracts/${c.id}/content`} download>
                        Download Pact
                      </a>
                    </td>
                    <td>
                      <code title={c.consumer_build}>
                        {short(c.consumer_build)}
                      </code>
                    </td>
                    <td>{c.interaction_count}</td>
                    <td>
                      {b.required_contract_id === c.id
                        ? b.status === "RETIRED"
                          ? "Historical pin"
                          : "Protected"
                        : "Not selected"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {contracts.data?.length === 0 && (
            <Empty>No contracts registered for this binding.</Empty>
          )}
          {b.status !== "RETIRED" && (
            <div className="two-columns">
              <Form
                title="Register a Pact contract"
                submit="Register contract"
                {...register}
                onSubmit={(data) =>
                  register.run(async () => {
                    await send("/contracts", {
                      bindingId: id,
                      consumerBuild: text(data, "build"),
                      pact,
                    });
                    refresh();
                  })
                }
              >
                <Field label="Consumer build SHA-256">
                  <input
                    name="build"
                    required
                    pattern="[a-f0-9]{64}"
                    maxLength={64}
                    spellCheck={false}
                  />
                </Field>
                <DocumentInput label="Pact" value={pact} onChange={setPact} />
              </Form>
              <div className="stack">
                {!b.required_contract_id && (
                  <Form
                    title="Select the required contract"
                    submit="Protect this contract"
                    {...pin}
                    onSubmit={(data) =>
                      pin.run(async () => {
                        await send(`/bindings/${id}/required-contract`, {
                          contractId: text(data, "contract"),
                          expectedRevision: b.revision,
                        });
                        refresh();
                      })
                    }
                  >
                    <Field label="Required contract">
                      <select name="contract" required>
                        <option value="">Choose a contract</option>
                        {contracts.data?.map((c) => (
                          <option value={c.id} key={c.id}>
                            {short(c.consumer_build)} · {c.interaction_count}{" "}
                            interactions
                          </option>
                        ))}
                      </select>
                    </Field>
                    <label className="check">
                      <input type="checkbox" required />I understand this
                      expectation cannot be replaced in place.
                    </label>
                  </Form>
                )}
                {b.status === "ACTIVE" && (
                  <Form
                    title="Start a migration"
                    submit="Mark migrating"
                    {...migrate}
                    onSubmit={() =>
                      migrate.run(async () => {
                        await send(
                          `/bindings/${id}/status`,
                          { status: "MIGRATING", expectedRevision: b.revision },
                          "PATCH",
                        );
                        refresh();
                      })
                    }
                  >
                    <p className="help">
                      The old version remains protected until the runner
                      confirms this consumer’s target contract in an active
                      deployment.
                    </p>
                    <label className="check">
                      <input type="checkbox" required />
                      Keep this binding protected during migration.
                    </label>
                  </Form>
                )}
                {b.status === "MIGRATING" && (
                  <p className="notice">
                    Migration is in progress. Completion requires a verified
                    target and the trusted local runner.
                  </p>
                )}
              </div>
            </div>
          )}
        </>
      )}
    </section>
  );
}
export function VerificationView({ id }: { id: string }) {
  const report = useRemote<Verification>(`/verifications/${id}`);
  const v = report.data;
  return (
    <>
      <a href="#consumers" className="breadcrumb">
        Consumers
      </a>
      <PageTitle
        title="Contract verification"
        description="Observed behavior for an exact provider and consumer contract selection."
      />
      <Notice error={report.error} />
      {report.loading && <Loading />}
      {v && (
        <>
          <div
            className={`decision-banner ${v.status === "PASS" ? "" : "blocked"}`}
          >
            <div>
              <Badge value={v.status} />
              <h2>
                {v.status === "PASS"
                  ? "Selected interactions passed"
                  : "Selected interactions failed"}
              </h2>
              <p>
                This local runner attestation does not authorize release on its
                own.
              </p>
            </div>
            <button onClick={() => exportJson(`verification-${id}.json`, v)}>
              Export verification JSON
            </button>
          </div>
          <section className="panel content-panel">
            <h2>Verified artifact</h2>
            <dl>
              <dt>Provider image</dt>
              <dd>
                <code>{v.providerImageId}</code>
              </dd>
              <dt>Configuration hash</dt>
              <dd>
                <code>{v.configurationHash}</code>
              </dd>
              <dt>Evidence trust</dt>
              <dd>{v.evidenceTrust.replaceAll("_", " ")}</dd>
              <dt>Interactions executed / expected</dt>
              <dd>
                {v.nativeEvidence.executedInteractions ?? "Unknown"} /{" "}
                {v.nativeEvidence.expectedInteractions ?? "Unknown"}
              </dd>
            </dl>
          </section>
          <section className="panel content-panel">
            <h2>Interaction results</h2>
            <ul className="record-list">
              {v.nativeEvidence.outcomes?.map((o, i) => (
                <li key={i}>
                  <div>
                    <strong>{o.consumer}</strong>
                    <p>{o.interaction}</p>
                  </div>
                  <Badge value={o.status} />
                </li>
              ))}
            </ul>
            <h2>Selected contracts</h2>
            <ul className="record-list">
              {v.selectedContracts.map((c) => (
                <li key={c.contractId}>
                  <div>
                    Contract {short(c.contractId)}
                    <small>
                      Build {short(c.consumerBuild)} · Binding revision{" "}
                      {c.bindingRevision} · {c.bindingStatus}
                    </small>
                  </div>
                  <a
                    href={`/api/v1/contracts/${c.contractId}/content`}
                    download
                  >
                    Download Pact
                  </a>
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
    </>
  );
}
