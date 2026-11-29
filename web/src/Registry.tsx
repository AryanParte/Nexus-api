import { useState } from "react";
import {
  send,
  date,
  short,
  type Api,
  type Line,
  type Revision,
  type Binding,
} from "./management";
import {
  useRemote,
  useAction,
  PageTitle,
  Form,
  Field,
  Notice,
  Empty,
  Loading,
  Badge,
  DocumentInput,
  text,
} from "./ui";
export function Registry() {
  const [tick, setTick] = useState(0),
    [search, setSearch] = useState("");
  const apis = useRemote<Api[]>("/apis", tick, true),
    action = useAction();
  const filtered = apis.data?.filter((a) =>
    (a.name + " " + a.owner).toLowerCase().includes(search.toLowerCase()),
  );
  return (
    <>
      <PageTitle
        title="API registry"
        description="One place for your APIs, versions, and downstream dependencies."
        action={
          <button onClick={() => setTick(tick + 1)}>Refresh registry</button>
        }
      />
      <div className="split-layout">
        <section className="panel content-panel">
          <div className="section-heading">
            <h2>Registered APIs</h2>
            <span className="subtle">{apis.data?.length ?? "—"} APIs</span>
          </div>
          <Field label="Search APIs">
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search name or owner"
            />
          </Field>
          <Notice error={apis.error} />
          {apis.loading && <Loading />}
          {filtered?.length === 0 && (
            <Empty>
              {apis.data?.length
                ? "No APIs match this search."
                : "Register your first API to start tracking its evolution."}
            </Empty>
          )}
          <div className="api-list">
            {filtered?.map((a) => (
              <a className="api-card" href={"#api/" + a.id} key={a.id}>
                <span className="api-symbol" aria-hidden="true">
                  {"{ }"}
                </span>
                <div>
                  <h3>{a.name}</h3>
                  <p>{a.description || "No description yet."}</p>
                  <small>Owner · {a.owner}</small>
                </div>
                <span className="card-link">View API</span>
              </a>
            ))}
          </div>
        </section>
        <Form
          title="Register an API"
          submit="Register API"
          {...action}
          onSubmit={(data) =>
            action.run(async () => {
              const api = await send<Api>("/apis", {
                name: text(data, "name"),
                owner: text(data, "owner"),
                description: text(data, "description"),
              });
              location.hash = "api/" + api.id;
            })
          }
        >
          <Field
            label="API name"
            hint="Lowercase letters, digits, and hyphens."
          >
            <input
              name="name"
              pattern="[a-z](?:[a-z0-9]|-){0,79}"
              required
              maxLength={80}
              placeholder="orders"
            />
          </Field>
          <Field label="Owner">
            <input
              name="owner"
              required
              maxLength={120}
              placeholder="commerce-platform"
            />
          </Field>
          <Field label="Description">
            <textarea
              name="description"
              maxLength={2000}
              rows={3}
              placeholder="What does this API provide?"
            />
          </Field>
        </Form>
      </div>
    </>
  );
}
export function ApiDetail({ id }: { id: string }) {
  const [tick, setTick] = useState(0),
    [selected, setSelected] = useState("");
  const api = useRemote<Api>(`/apis/${id}`, tick),
    lines = useRemote<Line[]>(`/apis/${id}/lines`, tick, true),
    action = useAction();
  const lineId = selected || lines.data?.[0]?.id || "";
  return (
    <>
      <a className="breadcrumb" href="#registry">
        API registry
      </a>
      <PageTitle
        title={api.data?.name || "API detail"}
        description={
          api.data?.description || "Version history and consumer relationships."
        }
        action={<button onClick={() => setTick(tick + 1)}>Refresh API</button>}
      />
      <Notice error={api.error || lines.error} />
      {api.loading && <Loading />}
      {api.data && (
        <div className="meta-strip">
          <span>
            Owner <strong>{api.data.owner}</strong>
          </span>
          <span>
            API ID <code>{api.data.id}</code>
          </span>
        </div>
      )}
      <div className="split-layout">
        <section>
          <div className="panel content-panel">
            <div className="section-heading">
              <h2>Version lines</h2>
              <span className="subtle">
                Explicit versions. Stable expectations.
              </span>
            </div>
            <div className="line-tabs">
              {lines.data?.map((l) => (
                <button
                  key={l.id}
                  aria-pressed={lineId === l.id}
                  onClick={() => setSelected(l.id)}
                >
                  {l.name}
                  <Badge value={l.status} />
                </button>
              ))}
            </div>
            {lines.data?.length === 0 && (
              <Empty>
                Add a version line, then upload its first specification.
              </Empty>
            )}
          </div>
          {lineId && <VersionDetail key={lineId + ":" + tick} id={lineId} />}
        </section>
        <div className="stack">
          <Form
            title="Add a version line"
            submit="Add version line"
            {...action}
            onSubmit={(data) =>
              action.run(async () => {
                const line = await send<Line>(`/apis/${id}/lines`, {
                  name: text(data, "name"),
                });
                setSelected(line.id);
                setTick(tick + 1);
              })
            }
          >
            <Field label="Version line name">
              <input
                name="name"
                required
                maxLength={40}
                pattern="[a-zA-Z0-9](?:[a-zA-Z0-9._]|-){0,39}"
                placeholder="v1"
              />
            </Field>
            <p className="help">
              New lines start as drafts. Uploading a specification does not
              publish it.
            </p>
          </Form>
          {api.data && (
            <EditApi
              key={api.data.revision}
              api={api.data}
              refresh={() => setTick(tick + 1)}
            />
          )}
        </div>
      </div>
    </>
  );
}
function EditApi({ api, refresh }: { api: Api; refresh: () => void }) {
  const action = useAction();
  return (
    <details className="panel disclosure">
      <summary>Edit API details</summary>
      <Form
        title="API details"
        submit="Save details"
        {...action}
        onSubmit={(data) =>
          action.run(async () => {
            await send(
              `/apis/${api.id}`,
              {
                owner: text(data, "owner"),
                description: text(data, "description"),
                expectedRevision: api.revision,
              },
              "PATCH",
            );
            refresh();
          })
        }
      >
        <Field label="API owner">
          <input
            name="owner"
            defaultValue={api.owner}
            required
            maxLength={120}
          />
        </Field>
        <Field label="API description">
          <textarea
            name="description"
            defaultValue={api.description}
            maxLength={2000}
          />
        </Field>
      </Form>
    </details>
  );
}
function VersionDetail({ id }: { id: string }) {
  const [tick, setTick] = useState(0),
    [spec, setSpec] = useState("");
  const line = useRemote<Line>(`/lines/${id}`, tick),
    revisions = useRemote<Revision[]>(`/lines/${id}/revisions`, tick, true),
    bindings = useRemote<Binding[]>(`/lines/${id}/bindings`, tick, true),
    action = useAction(),
    lifecycle = useAction();
  const ordered = revisions.data?.toSorted((a, b) =>
    b.created_at.localeCompare(a.created_at),
  );
  return (
    <div className="stack">
      <section className="panel content-panel">
        <div className="section-heading">
          <h2>Specification history</h2>
          <a href="#compare">Compare revisions</a>
        </div>
        <Notice error={line.error || revisions.error || bindings.error} />
        {revisions.loading && <Loading />}
        <p className="help">
          {bindings.data?.filter(
            (b) => b.status === "ACTIVE" || b.status === "MIGRATING",
          ).length ?? "—"}{" "}
          protected consumer bindings on this line. Uploaded revisions are
          immutable.
        </p>
        {ordered?.length === 0 && (
          <Empty>No specifications uploaded yet.</Empty>
        )}
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Revision</th>
                <th>Uploaded</th>
                <th>Content identity</th>
                <th>Specification</th>
              </tr>
            </thead>
            <tbody>
              {ordered?.map((r) => (
                <tr key={r.id}>
                  <td>
                    <strong>{r.label}</strong>
                    <small>{short(r.id)}</small>
                  </td>
                  <td>{date(r.created_at)}</td>
                  <td>
                    <code title={r.sha256}>{short(r.sha256)}</code>
                  </td>
                  <td>
                    <a href={`/api/v1/revisions/${r.id}/content`} download>
                      Download
                    </a>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      {line.data?.status !== "RETIRED" && (
        <Form
          title="Upload a specification"
          submit="Upload specification"
          {...action}
          onSubmit={(data) =>
            action.run(async () => {
              await send(`/lines/${id}/revisions`, {
                label: text(data, "label"),
                specification: spec,
              });
              setSpec("");
              setTick(tick + 1);
            })
          }
        >
          <Field label="Revision label">
            <input name="label" required maxLength={80} placeholder="1.0.0" />
          </Field>
          <DocumentInput label="OpenAPI" value={spec} onChange={setSpec} />
        </Form>
      )}
      {line.data?.status === "ACTIVE" && (
        <Form
          title="Deprecate this version line"
          submit="Mark deprecated"
          {...lifecycle}
          onSubmit={() =>
            lifecycle.run(async () => {
              await send(`/lines/${id}/deprecate`, {
                expectedRevision: line.data!.revision,
              });
              setTick(tick + 1);
            })
          }
        >
          <p className="help">
            Deprecation keeps every compatibility and consumer check in place.
            Retirement requires a gated release and no protected consumers.
          </p>
          <label className="check">
            <input type="checkbox" required />
            Keep supporting this line while consumers migrate.
          </label>
        </Form>
      )}
    </div>
  );
}
