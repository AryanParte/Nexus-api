import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import App from './App';

const snapshot = {
  name: 'Nexus', version: '0.1.0', status: 'UP',
  installationId: 'a6e9587b-d703-499d-aa2c-d9d4cc7d3b05',
  startedAt: '2026-11-28T23:00:00Z', database: { status: 'UP' }, schemaVersion: '1',
};
const response = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { 'Content-Type': 'application/json' },
});

describe('live system overview', () => {
  it('keeps services unconfirmed while loading and displays a validated live response', async () => {
    let resolve!: (result: Response) => void;
    const fetchMock = vi.fn(() => new Promise<Response>((done) => { resolve = done; }));
    vi.stubGlobal('fetch', fetchMock);
    render(<App />);
    expect(screen.getByText('Checking your connection')).toBeInTheDocument();
    expect(screen.queryByText('Connected')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Refresh' })).toBeDisabled();
    resolve(response(snapshot));
    expect(await screen.findByText('Your workspace is connected')).toBeInTheDocument();
    expect(screen.getAllByText('Connected')).toHaveLength(2);
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/system', expect.objectContaining({ cache: 'no-store' }));
  });

  it('recovers from an unavailable backend through an explicit retry', async () => {
    vi.stubGlobal('fetch', vi.fn()
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(response(snapshot)));
    render(<App />);
    expect(await screen.findByText('Connection unavailable')).toBeInTheDocument();
    expect(screen.getAllByText('Not verified')).toHaveLength(2);
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Your workspace is connected')).toBeInTheDocument();
  });

  it('never marks an incomplete or unhealthy payload connected', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({ ...snapshot, database: { status: 'DOWN' } })));
    render(<App />);
    expect(await screen.findByText('Connection unavailable')).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('unexpected status response');
    expect(screen.queryByText('Connected')).not.toBeInTheDocument();
  });

  it('preserves a safe server explanation and request ID for troubleshooting', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(response({
      status: 503, detail: 'Database is unavailable.', requestId: 'request-123',
    }, 503)));
    render(<App />);
    expect(await screen.findByRole('alert')).toHaveTextContent('Database is unavailable.');
    fireEvent.click(screen.getByText('Connection details'));
    expect(screen.getByText('request-123')).toBeInTheDocument();
    expect(screen.queryByText('Connected')).not.toBeInTheDocument();
  });
});
