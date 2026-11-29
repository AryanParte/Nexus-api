import { useCallback, useEffect, useRef, useState } from 'react';
import { getSystem, SystemApiError, type SystemSnapshot } from './api';

type Connection =
  | { kind: 'loading' }
  | { kind: 'ready'; snapshot: SystemSnapshot; checkedAt: Date }
  | { kind: 'error'; error: SystemApiError; checkedAt: Date };

function BrandMark() {
  return <svg width="32" height="32" viewBox="0 0 32 32" fill="none" aria-hidden="true">
    <path d="M5 24V8h6l10 16h6V8" stroke="currentColor" strokeWidth="3" strokeLinejoin="round" />
    <path d="m5 8 22 16" stroke="currentColor" strokeWidth="1.5" opacity=".45" />
  </svg>;
}

function RefreshIcon({ spinning }: { spinning: boolean }) {
  return <svg className={spinning ? 'spin' : ''} width="16" height="16" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path d="M20 11a8 8 0 0 0-14-5L3 9m0 0V3m0 6h6M4 13a8 8 0 0 0 14 5l3-3m0 0v6m0-6h-6" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" />
  </svg>;
}

function ServiceIcon({ database = false }: { database?: boolean }) {
  return <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    {database ? <>
      <ellipse cx="12" cy="5" rx="7" ry="3" stroke="currentColor" strokeWidth="1.5" />
      <path d="M5 5v7c0 1.7 3.1 3 7 3s7-1.3 7-3V5M5 12v7c0 1.7 3.1 3 7 3s7-1.3 7-3v-7" stroke="currentColor" strokeWidth="1.5" />
    </> : <>
      <rect x="3" y="4" width="18" height="16" rx="3" stroke="currentColor" strokeWidth="1.5" />
      <path d="m9 9-3 3 3 3m6-6 3 3-3 3" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
    </>}
  </svg>;
}

export default function Overview() {
  const [connection, setConnection] = useState<Connection>({ kind: 'loading' });
  const pending = useRef<AbortController | null>(null);

  const refresh = useCallback(async () => {
    pending.current?.abort();
    const controller = new AbortController();
    pending.current = controller;
    const timeout = setTimeout(() => controller.abort(), 8_000);
    setConnection({ kind: 'loading' });
    try {
      const snapshot = await getSystem(controller.signal);
      if (pending.current === controller) setConnection({ kind: 'ready', snapshot, checkedAt: new Date() });
    } catch (error) {
      if (pending.current !== controller) return;
      const problem = controller.signal.aborted
        ? new SystemApiError('The connection check timed out. Check the local services and try again.')
        : error instanceof SystemApiError
          ? error
          : new SystemApiError('Nexus could not be reached. Make sure the local backend is running, then try again.');
      setConnection({ kind: 'error', error: problem, checkedAt: new Date() });
    } finally {
      clearTimeout(timeout);
    }
  }, []);

  useEffect(() => {
    void refresh();
    return () => { pending.current?.abort(); pending.current = null; };
  }, [refresh]);

  const ready = connection.kind === 'ready';
  const loading = connection.kind === 'loading';
  const serviceState = ready ? 'Connected' : loading ? 'Checking' : 'Not verified';
  const checkedTime = !loading
    ? new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit', second: '2-digit' }).format(connection.checkedAt)
    : null;

  return <>
      <div className="page-intro">
        <p className="eyebrow">WORKSPACE / OVERVIEW</p>
        <h1>Platform overview</h1>
        <p className="intro-copy">Your starting point for safer API changes.</p>
      </div>

      <div className="overview-grid">
        <section className="connection-panel panel" aria-labelledby="connection-title" aria-busy={loading}>
          <div className="panel-heading">
            <div><p className="eyebrow">LOCAL ENVIRONMENT</p><h2 id="connection-title">System connection</h2></div>
            <button className="refresh-button" onClick={() => void refresh()} disabled={loading}>
              <RefreshIcon spinning={loading} />{connection.kind === 'error' ? 'Try again' : 'Refresh'}
            </button>
          </div>

          <div className={`connection-summary ${connection.kind}`} role="status" aria-live="polite">
            <span className="status-emblem" aria-hidden="true">{ready ? '✓' : loading ? '↻' : '!'}</span>
            <div>
              <h3>{ready ? 'Your workspace is connected' : loading ? 'Checking your connection' : 'Connection unavailable'}</h3>
              <p>{ready ? 'The backend and database are responding.' : loading ? 'Contacting the local Nexus services…' : 'The latest check could not confirm service health.'}</p>
            </div>
          </div>

          {connection.kind === 'error' && <div className="error-detail" role="alert">{connection.error.message}</div>}

          <div className="service-list">
            <div className="service-row">
              <span className="service-icon"><ServiceIcon /></span>
              <div className="service-description"><h3>Backend API</h3><p>Platform services</p></div>
              <span className={`service-status ${connection.kind}`}><span className="status-dot" aria-hidden="true" />{serviceState}</span>
            </div>
            <div className="service-row">
              <span className="service-icon"><ServiceIcon database /></span>
              <div className="service-description"><h3>Database</h3><p>Persistent workspace data</p></div>
              <span className={`service-status ${connection.kind}`}><span className="status-dot" aria-hidden="true" />{serviceState}</span>
            </div>
          </div>

          <div className="connection-footer">
            <span className="check-note">{checkedTime ? `Last checked at ${checkedTime}` : 'Waiting for a response'}</span>
            <span className="live-note">Live service check</span>
          </div>

          {!loading && <details className="diagnostics">
            <summary>Connection details</summary>
            <dl>
              {ready && <>
                <div><dt>Platform version</dt><dd>{connection.snapshot.version}</dd></div>
                <div><dt>Installation</dt><dd className="mono">{connection.snapshot.installationId}</dd></div>
                <div><dt>Service started</dt><dd>{new Date(connection.snapshot.startedAt).toLocaleString()}</dd></div>
              </>}
              {connection.kind === 'error' && <>
                <div><dt>Endpoint</dt><dd className="mono">/api/v1/system</dd></div>
                {connection.error.requestId && <div><dt>Request ID</dt><dd className="mono">{connection.error.requestId}</dd></div>}
              </>}
            </dl>
          </details>}
        </section>

        <aside className="next-panel panel" aria-labelledby="next-title">
          <span className="coming-label">Backend available</span>
          <div className="registry-mark" aria-hidden="true">
            <span /><span /><span />
          </div>
          <h2 id="next-title">API registry</h2>
          <p>Keep specifications, versions, and consumer relationships together.</p>
          <div className="next-divider" />
          <p className="next-note">Register APIs and immutable specifications through the management API. Use the registry to upload specifications and compare changes.</p>
          <a className="primary link-button" href="#registry">Open API registry</a>
        </aside>
      </div>

      <footer className="page-footer"><span>Nexus</span><p>Built for careful API evolution.</p><span className="footer-local">Running locally</span></footer>
  </>;
}
