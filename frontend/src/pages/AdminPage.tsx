import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { api, messageOf, REASONS } from '../api';
import { Dialog, ErrorMessage, Field, useSubmit } from '../components';
import { codeOf, formatDateTime, hostOf, withoutScheme } from '../format';
import { useSession } from '../session';

const SHOWN_REPORTS = 5;

/** Every list loads and fails on its own, so that one failure does not hide the others. */
function useList<T>(request: () => Promise<T[]>) {
  const [items, setItems] = useState<T[] | null>(null);
  const [error, setError] = useState('');
  // A slow, older answer must not replace a newer one.
  const requestId = useRef(0);
  const load = useCallback(async () => {
    const current = ++requestId.current;
    try {
      const loaded = await request();
      if (current !== requestId.current) return;
      setItems(loaded);
      setError('');
    } catch (e) {
      if (current === requestId.current) setError(messageOf(e));
    }
  }, [request]);
  return { items, error, load };
}

export function AdminPage() {
  const { account } = useSession();
  const reported = useList(api.reportedLinks);
  const suspended = useList(api.suspendedLinks);
  const blocked = useList(api.blockedDomains);
  const [link, setLink] = useState('');
  const [website, setWebsite] = useState('');
  const [blocking, setBlocking] = useState<string | null>(null);

  const load = useCallback(async () => {
    await Promise.allSettled([reported.load(), suspended.load(), blocked.load()]);
  }, [reported.load, suspended.load, blocked.load]);

  useEffect(() => {
    if (account?.admin) load();
  }, [account?.admin, load]);

  const suspending = useSubmit(async () => {
    await api.suspend(codeOf(link));
    setLink('');
    load();
  });
  const blockingWebsite = useSubmit(async () => {
    await api.block(hostOf(website));
    setWebsite('');
    load();
  });

  if (!account?.admin) return <Navigate to="/" replace />;
  return (
    <main>
      <h1>Admin</h1>
      <h2>Reported links</h2>
      <ListStatus list={reported} empty="There are no reports to check." reload={load} />
      <ul className="links">
        {reported.items?.map(({ url, reports }) => (
          <li className="card" key={url.code}>
            <div className="grow">
              <p className="short">{withoutScheme(url.shortUrl)}</p>
              <p className="wrap">{url.longUrl}</p>
              {reports.slice(0, SHOWN_REPORTS).map((report, index) => (
                <p className="wrap small" key={index}>
                  <strong>{REASONS[report.reason]}</strong>{report.details && `: ${report.details}`}
                  <span className="muted"> · {formatDateTime(report.createdAt)}</span>
                </p>
              ))}
              {reports.length > SHOWN_REPORTS && (
                <p className="muted small">and {reports.length - SHOWN_REPORTS} more reports</p>
              )}
            </div>
            <div className="row">
              <ActionButton className="danger" action={() => api.suspend(url.code)} onDone={load}>Suspend</ActionButton>
              <button onClick={() => setBlocking(hostOf(url.longUrl))}>Block website</button>
              <ActionButton action={() => api.dismissReports(url.code)} onDone={load}>Dismiss</ActionButton>
            </div>
          </li>
        ))}
      </ul>

      <h2>Suspended links</h2>
      <form className="inline" onSubmit={suspending.submit}>
        <Field label="Suspend a link" placeholder={`${window.location.host}/abc123`} required
          value={link} onChange={(e) => setLink(e.target.value)} />
        <button className="danger" disabled={suspending.busy}>Suspend</button>
        <ErrorMessage>{suspending.error}</ErrorMessage>
      </form>
      <ListStatus list={suspended} reload={load} />
      <ul className="links">
        {suspended.items?.map((url) => (
          <li className="card" key={url.code}>
            <div className="grow">
              <p className="short">{withoutScheme(url.shortUrl)}</p>
              <p className="wrap muted">{url.longUrl}</p>
            </div>
            <div className="row">
              <ActionButton action={() => api.restore(url.code)} onDone={load}>Restore</ActionButton>
            </div>
          </li>
        ))}
      </ul>

      <h2>Blocked websites</h2>
      <form className="inline" onSubmit={blockingWebsite.submit}>
        <Field label="Block a website and its subdomains" placeholder="example.com" required
          value={website} onChange={(e) => setWebsite(e.target.value)} />
        <button className="danger" disabled={blockingWebsite.busy}>Block</button>
        <ErrorMessage>{blockingWebsite.error}</ErrorMessage>
      </form>
      <ListStatus list={blocked} reload={load} />
      <ul className="links">
        {blocked.items?.map((domain) => (
          <li className="card" key={domain}>
            <p className="grow wrap">{domain}</p>
            <div className="row">
              <ActionButton action={() => api.unblock(domain)} onDone={load}>Unblock</ActionButton>
            </div>
          </li>
        ))}
      </ul>

      {blocking && (
        <Dialog title={`Block ${blocking}?`} onClose={() => setBlocking(null)}>
          <p>All links to this website and its subdomains stop working within a few seconds, until you unblock it.</p>
          <div className="row end">
            <button autoFocus onClick={() => setBlocking(null)}>Cancel</button>
            <ActionButton className="danger solid" action={() => api.block(blocking)}
              onDone={async () => {
                setBlocking(null);
                await load();
              }}>
              Block
            </ActionButton>
          </div>
        </Dialog>
      )}
    </main>
  );
}

function ListStatus({ list, empty, reload }: {
  list: { items: unknown[] | null; error: string };
  empty?: string;
  reload: () => Promise<void>;
}) {
  const { submit, busy } = useSubmit(reload);
  if (list.error) {
    return (
      <>
        <ErrorMessage>Could not load this list. {list.error}</ErrorMessage>
        <button disabled={busy} onClick={() => submit()}>Try again</button>
      </>
    );
  }
  if (!list.items) return <p className="muted">Loading…</p>;
  return empty && list.items.length === 0 ? <p className="muted">{empty}</p> : null;
}

function ActionButton({ action, onDone, className, children }: {
  action: () => Promise<void>;
  onDone: () => Promise<void>;
  className?: string;
  children: ReactNode;
}) {
  const { submit, busy, error } = useSubmit(async () => {
    await action();
    await onDone();
  });
  return (
    <>
      <button className={className} disabled={busy} onClick={() => submit()}>{children}</button>
      <ErrorMessage>{error}</ErrorMessage>
    </>
  );
}
