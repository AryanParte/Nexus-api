export interface SystemSnapshot {
  name: string;
  version: string;
  status: 'UP';
  installationId: string;
  startedAt: string;
  database: { status: 'UP' };
  schemaVersion: string;
}

export class SystemApiError extends Error {
  constructor(message: string, readonly requestId?: string) {
    super(message);
    this.name = 'SystemApiError';
  }
}

function object(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function nonempty(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0;
}

function isSnapshot(value: unknown): value is SystemSnapshot {
  return object(value)
    && nonempty(value.name)
    && nonempty(value.version)
    && value.status === 'UP'
    && typeof value.installationId === 'string'
    && /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i.test(value.installationId)
    && typeof value.startedAt === 'string'
    && Number.isFinite(Date.parse(value.startedAt))
    && object(value.database)
    && value.database.status === 'UP'
    && nonempty(value.schemaVersion);
}

export async function getSystem(signal: AbortSignal): Promise<SystemSnapshot> {
  const response = await fetch('/api/v1/system', {
    signal,
    cache: 'no-store',
    headers: { Accept: 'application/json' },
  });
  let payload: unknown;
  try {
    payload = await response.json();
  } catch {
    throw new SystemApiError('Nexus returned an unreadable response. Try again after checking the backend.');
  }
  if (!response.ok) {
    const detail = object(payload) && nonempty(payload.detail)
      ? payload.detail.slice(0, 300)
      : 'Nexus is temporarily unavailable. Check the local services and try again.';
    const requestId = object(payload) && nonempty(payload.requestId)
      ? payload.requestId.slice(0, 128)
      : undefined;
    throw new SystemApiError(detail, requestId);
  }
  if (!isSnapshot(payload)) {
    throw new SystemApiError('Nexus returned an unexpected status response. Check the backend version and try again.');
  }
  return payload;
}
