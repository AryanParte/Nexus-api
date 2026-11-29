export interface Api {
  id: string;
  name: string;
  owner: string;
  description: string;
  revision: number;
}
export interface Line {
  id: string;
  api_id: string;
  name: string;
  status: string;
  revision: number;
}
export interface Revision {
  id: string;
  line_id: string;
  label: string;
  sha256: string;
  created_at: string;
}
export interface Consumer {
  id: string;
  name: string;
  owner: string;
}
export interface Binding {
  id: string;
  consumer_id: string;
  line_id: string;
  status: string;
  revision: number;
  required_contract_id: string | null;
}
export interface Contract {
  id: string;
  consumer_name: string;
  consumer_build: string;
  sha256: string;
  interaction_count: number;
  provider_name: string;
}
export interface AnalysisSummary {
  id: string;
  baseline_id: string;
  candidate_id: string;
  status: string;
  decision: string;
  created_at: string;
}
export interface Analysis {
  id: string;
  status: string;
  structuralDecision: string;
  comparisonKind: string;
  message: string;
  completedAt: string;
  consumerSnapshotAt: string;
  baselineRevisionId: string;
  candidateRevisionId: string;
  baselineHash: string;
  candidateHash: string;
  engineVersion: string;
  policyVersion: string;
  findings: {
    ruleId: string;
    message: string;
    method: string;
    path: string;
    severity: string;
    blocking: boolean;
    guidance: string;
  }[];
  consumers: {
    binding_id: string;
    consumer_name: string;
    status: string;
    assessment: string;
    contractVerification: string;
  }[];
}
export interface VerificationSummary {
  id: string;
  status: string;
  provider_image_id: string;
  configuration_hash: string;
  created_at: string;
}
export interface Verification {
  id: string;
  status: string;
  providerImageId: string;
  configurationHash: string;
  evidenceTrust: string;
  selectedContracts: {
    contractId: string;
    consumerBuild: string;
    bindingStatus: string;
    bindingRevision: number;
  }[];
  nativeEvidence: {
    expectedInteractions?: number;
    executedInteractions?: number;
    passedInteractions?: number;
    outcomes?: { consumer: string; interaction: string; status: string }[];
  };
}
export interface Surface {
  lineId: string;
  revisionId: string;
  analysisIds: string[];
  verificationIds: string[];
}
export interface Candidate {
  id: string;
  action: string;
  providerImageId: string;
  configurationHash: string;
  surfaces: Surface[];
  retireLineIds: string[];
}
export interface Decision {
  id: string;
  decision: string;
  action: string;
  registryEpoch: number;
  providerImageId: string;
  configurationHash: string;
  policyVersion: string;
  engineVersion: string;
  verifierVersion: string;
  manifest: Record<string, string>;
  reasons: { code: string; detail: string }[];
  request: Candidate;
  requiredChecks: Record<string, unknown>[];
}
export interface DecisionSummary {
  id: string;
  decision: string;
  action: string;
  provider_image_id: string;
  created_at: string;
  registry_epoch: number;
}
export interface Attempt {
  id: string;
  decision_id: string;
  state: string;
  fence: number;
  created_at: string;
}
export interface Deployment {
  registry_epoch: number;
  active_attempt: string | null;
  reserved_attempt: string | null;
}
export class ApiError extends Error {
  constructor(
    message: string,
    readonly code = "",
    readonly requestId = "",
    readonly status = 0,
  ) {
    super(message);
  }
}
export async function request<T>(
  path: string,
  options: { signal?: AbortSignal; method?: string; body?: unknown } = {},
): Promise<T> {
  const controller = new AbortController();
  const abort = () => controller.abort();
  options.signal?.addEventListener("abort", abort, { once: true });
  if (options.signal?.aborted) controller.abort();
  const timer = setTimeout(abort, 60_000);
  try {
    const body =
      options.body === undefined ? undefined : JSON.stringify(options.body);
    if (body && new TextEncoder().encode(body).length > 1048576)
      throw new ApiError(
        "The encoded request exceeds 1 MiB. Use a smaller document.",
        "PAYLOAD_TOO_LARGE",
      );
    const response = await fetch("/api/v1" + path, {
      signal: controller.signal,
      cache: "no-store",
      redirect: "error",
      method: options.method || "GET",
      body,
      headers: {
        Accept: "application/json",
        ...(body
          ? { "Content-Type": "application/json", "X-Nexus-Request": "1" }
          : {}),
      },
    });
    const value = await response.json().catch(() => {
      throw new ApiError(
        "The service returned an unreadable response. Refresh before retrying a change.",
      );
    });
    if (!response.ok)
      throw new ApiError(
        value.detail || "The request failed.",
        value.code,
        value.requestId,
        response.status,
      );
    return value as T;
  } catch (e) {
    if (e instanceof ApiError) throw e;
    throw new ApiError(
      controller.signal.aborted
        ? "The request was interrupted or timed out. A submitted change may have been saved; refresh before retrying."
        : "The service could not be reached. Refresh before retrying a change.",
    );
  } finally {
    clearTimeout(timer);
    options.signal?.removeEventListener("abort", abort);
  }
}
export async function collection<T>(
  path: string,
  signal?: AbortSignal,
): Promise<T[]> {
  const items: T[] = [];
  for (let offset = 0; offset <= 10000; offset += 100) {
    const page = await request<T[]>(
      `${path}${path.includes("?") ? "&" : "?"}limit=100&offset=${offset}`,
      { signal },
    );
    if (!Array.isArray(page))
      throw new ApiError(
        "Unexpected list response. Refresh and check the backend version.",
      );
    items.push(...page);
    if (page.length < 100) return items;
  }
  throw new ApiError(
    "This collection exceeds the supported browsing limit. Use a narrower API query.",
  );
}
export const send = <T>(path: string, body: unknown, method = "POST") =>
  request<T>(path, { method, body });
export function exportJson(name: string, value: unknown) {
  const url = URL.createObjectURL(
    new Blob([JSON.stringify(value, null, 2) + "\n"], {
      type: "application/json",
    }),
  );
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
export const date = (value: string) => new Date(value).toLocaleString();
export const short = (value: string) =>
  value.length > 16 ? value.slice(0, 12) + "…" : value;
