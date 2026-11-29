import {
  useEffect,
  useRef,
  useState,
  useId,
  cloneElement,
  isValidElement,
  type ReactElement,
  type ReactNode,
  type FormEvent,
} from "react";
import {
  ApiError,
  collection,
  request,
  type Api,
  type Line,
} from "./management";
export function useRemote<T>(path: string | null, tick = 0, list = false) {
  const key = `${path}:${tick}:${list}`;
  const [state, setState] = useState<{ key: string; data?: T; error?: Error }>({
    key: "",
  });
  useEffect(() => {
    if (!path) return;
    const controller = new AbortController();
    setState({ key });
    (list
      ? collection(path, controller.signal)
      : request(path, { signal: controller.signal })
    )
      .then((data) => {
        if (!controller.signal.aborted) setState({ key, data: data as T });
      })
      .catch((error) => {
        if (!controller.signal.aborted) setState({ key, error });
      });
    return () => controller.abort();
  }, [path, key, list]);
  return state.key === key
    ? { ...state, loading: !!path && !state.data && !state.error }
    : { key, data: undefined, error: undefined, loading: !!path };
}
export function useAction() {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState<Error>();
  const running = useRef(false);
  async function run(action: () => Promise<void>) {
    if (running.current) return;
    running.current = true;
    setBusy(true);
    setError(undefined);
    try {
      await action();
    } catch (e) {
      setError(e instanceof Error ? e : new Error("The action failed."));
    } finally {
      running.current = false;
      setBusy(false);
    }
  }
  return { busy, error, run };
}
export function Notice({ error }: { error?: Error }) {
  return error ? (
    <div role="alert" className="notice error">
      <strong>
        {error instanceof ApiError && error.status === 409
          ? "The workspace changed or this action is protected."
          : "Unable to complete this request."}
      </strong>
      <p>{error.message}</p>
      {error instanceof ApiError && (
        <small>
          {error.code}
          {error.requestId && ` · Request ${error.requestId}`}
        </small>
      )}
      <p>Refresh the view and review the current state before trying again.</p>
    </div>
  ) : null;
}
export function Badge({ value }: { value: string }) {
  const good = ["ALLOW", "PASS", "ACTIVE", "SUCCEEDED", "COMPLETE"].includes(
      value,
    ),
    bad = ["BLOCK", "FAIL", "ERROR", "RECOVERY_REQUIRED"].includes(value);
  return (
    <span className={`badge ${good ? "good" : bad ? "bad" : "neutral"}`}>
      {value.replaceAll("_", " ")}
    </span>
  );
}
export function PageTitle({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="view-title">
      <div>
        <p className="eyebrow">WORKSPACE / {title.toUpperCase()}</p>
        <h1>{title}</h1>
        <p className="intro-copy">{description}</p>
      </div>
      {action}
    </div>
  );
}
export function Empty({ children }: { children: ReactNode }) {
  return (
    <div className="empty">
      <span className="empty-icon" aria-hidden="true">
        ◇
      </span>
      <p>{children}</p>
    </div>
  );
}
export function Loading() {
  return (
    <p role="status" className="loading">
      Loading workspace data…
    </p>
  );
}
export function Field({
  label,
  children,
  hint,
}: {
  label: string;
  children: ReactNode;
  hint?: string;
}) {
  const id = useId();
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {isValidElement(children)
        ? cloneElement(children as ReactElement<Record<string, unknown>>, {
            id,
            "aria-describedby": hint ? id + "-hint" : undefined,
          })
        : children}
      {hint && <small id={id + "-hint"}>{hint}</small>}
    </div>
  );
}

export function Form({
  title,
  submit,
  children,
  busy,
  error,
  onSubmit,
}: {
  title: string;
  submit: string;
  children: ReactNode;
  busy: boolean;
  error?: Error;
  onSubmit: (data: FormData) => Promise<void>;
}) {
  return (
    <form
      className="panel form-panel"
      aria-label={title}
      onSubmit={(event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        void onSubmit(new FormData(event.currentTarget));
      }}
    >
      <h2>{title}</h2>
      <fieldset disabled={busy}>
        {children}
        <button className="primary" type="submit">
          {busy ? "Saving…" : submit}
        </button>
      </fieldset>
      <Notice error={error} />
    </form>
  );
}
export const text = (data: FormData, name: string) =>
  String(data.get(name) || "");
export function DocumentInput({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string;
  onChange: (text: string) => void;
}) {
  const [error, setError] = useState<Error>();
  const sequence = useRef(0);
  return (
    <div className="document-input">
      <Field
        label={`${label} file`}
        hint="JSON or YAML specification; Pact contracts must be JSON. Maximum encoded request: 1 MiB."
      >
        <input
          type="file"
          accept=".json,.yaml,.yml,application/json"
          onChange={async (e) => {
            const seq = ++sequence.current;
            const file = e.target.files?.[0];
            if (!file) return;
            setError(undefined);
            onChange("");
            try {
              if (file.size > 1048576)
                throw new Error("This file is larger than 1 MiB.");
              const content = await file.text();
              if (seq === sequence.current) onChange(content);
            } catch (err) {
              if (seq === sequence.current) setError(err as Error);
            }
          }}
        />
      </Field>
      <Field label={`${label} contents`}>
        <textarea
          value={value}
          rows={7}
          required
          spellCheck={false}
          onChange={(e) => {
            sequence.current++;
            setError(undefined);
            onChange(e.target.value);
          }}
        />
      </Field>
      <Notice error={error} />
    </div>
  );
}
export function ApiPicker({
  value,
  onChange,
  required = true,
}: {
  value: string;
  onChange: (id: string) => void;
  required?: boolean;
}) {
  const data = useRemote<Api[]>("/apis", 0, true);
  return (
    <>
      <Field label="API">
        <select
          value={value}
          onChange={(e) => onChange(e.target.value)}
          required={required}
          disabled={data.loading}
        >
          <option value="">Choose an API</option>
          {data.data?.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name}
            </option>
          ))}
        </select>
      </Field>
      <Notice error={data.error} />
    </>
  );
}
export function LinePicker({
  apiId,
  value,
  onChange,
  label = "Version line",
  tick = 0,
  required = true,
}: {
  apiId: string;
  value: string;
  onChange: (id: string) => void;
  label?: string;
  tick?: number;
  required?: boolean;
}) {
  const data = useRemote<Line[]>(
    apiId ? `/apis/${apiId}/lines` : null,
    tick,
    true,
  );
  return (
    <>
      <Field label={label}>
        <select
          value={value}
          required={required}
          disabled={!apiId || data.loading}
          onChange={(e) => onChange(e.target.value)}
        >
          <option value="">Choose a version line</option>
          {data.data?.map((l) => (
            <option key={l.id} value={l.id}>
              {l.name} · {l.status}
            </option>
          ))}
        </select>
      </Field>
      <Notice error={data.error} />
    </>
  );
}
