import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { api, Link, messageOf, REASONS, ReportedLink } from '../api';
import { Dialog, ErrorMessage, Field, useSubmit } from '../components';
import { codeOf, formatDateTime, hostOf, withoutScheme } from '../format';
import { useSession } from '../session';

const SHOWN_REPORTS = 5;

interface Lists {
  reported: ReportedLink[];
  suspended: Link[];
  blocked: string[];
}

export function AdminPage() {
  const { account } = useSession();
  const [lists, setLists] = useState<Lists | null>(null);
  const [error, setError] = useState('');
  const [link, setLink] = useState('');
  const [website, setWebsite] = useState('');
  const [blocking, setBlocking] = useState<string | null>(null);

  // A slow, older answer must not replace a newer one.
  const requestId = useRef(0);
  const load = useCallback(async () => {
    const current = ++requestId.current;
    try {
      const [reported, suspended, blocked] = await Promise.all([
        api.reportedLinks(), api.suspendedLinks(), api.blockedDomains(),
      ]);
      if (current !== requestId.current) return;
      setLists({ reported, suspended, blocked });
      setError('');
    } catch (e) {
      if (current === requestId.current) setError(messageOf(e));
    }
  }, []);

  useEffect(() => {
    if (account?.admin) load();
  }, [account?.admin, load]);

  const suspending = useSubmit(async () => {
    await api.suspend(codeOf(link));
    setLink('');
    await load();
  });
  const blockingWebsite = useSubmit(async () => {
    await api.block(hostOf(website));
    setWebsite('');
    await load();
  });

  if (!account?.admin) return <Navigate to="/" replace />;
  return (
    <main>
      <h1>Admin</h1>
      <ErrorMessage>{error}</ErrorMessage>
      {error && <button onClick={load}>Try again</button>}
      {!lists && !error && <p className="muted">Loading…</p>}
      {lists && (
        <>
          <h2>Reported links</h2>
          {lists.reported.length === 0 && <p className="muted">There are no reports to check.</p>}
          <ul className="links">
            {lists.reported.map(({ url, reports }) => (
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
          <ul className="links">
            {lists.suspended.map((url) => (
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
          <ul className="links">
            {lists.blocked.map((domain) => (
              <li className="card" key={domain}>
                <p className="grow wrap">{domain}</p>
                <div className="row">
                  <ActionButton action={() => api.unblock(domain)} onDone={load}>Unblock</ActionButton>
                </div>
              </li>
            ))}
          </ul>
        </>
      )}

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
