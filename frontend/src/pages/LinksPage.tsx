import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { api, Link, messageOf } from '../api';
import { CopyButton, Dialog, ErrorMessage, Field, useSubmit } from '../components';
import { formatDate, formatDateTime, fromLocalInput, toLocalInput, withoutScheme, withScheme } from '../format';

export function LinksPage() {
  const [links, setLinks] = useState<Link[] | null>(null);
  const [nextBefore, setNextBefore] = useState<number | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [editing, setEditing] = useState<Link | null>(null);
  const [deleting, setDeleting] = useState<Link | null>(null);

  const load = useCallback(async (before: number | null) => {
    setLoading(true);
    setError('');
    try {
      const page = await api.links(before);
      setLinks((shown) => (before && shown ? [...shown, ...page.items] : page.items));
      setNextBefore(page.nextBefore);
    } catch (e) {
      setError(messageOf(e));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load(null);
  }, [load]);

  return (
    <main>
      <div className="row spread">
        <h1>My links</h1>
        <RouterLink className="button primary" to="/">Create new</RouterLink>
      </div>
      <ErrorMessage>{error}</ErrorMessage>
      {error && !links && <button onClick={() => load(null)}>Try again</button>}
      {!links && loading && <p className="muted">Loading…</p>}
      {links?.length === 0 && (
        <div className="card center-text">
          <p>You have no links yet.</p>
          <RouterLink to="/">Create your first link</RouterLink>
        </div>
      )}
      <ul className="links">
        {links?.map((link) => (
          <li className="card" key={link.code}>
            <div className="grow">
              <a className="short" href={link.shortUrl} target="_blank" rel="noreferrer">
                {withoutScheme(link.shortUrl)}
              </a>
              <p className="muted clip" title={link.longUrl}>{link.longUrl}</p>
              <p className="muted small">Created {formatDate(link.createdAt)}<Expiry at={link.expiresAt} /></p>
              {link.suspended && (
                <p className="suspended small">Suspended: visitors cannot open this link, because it may be harmful.</p>
              )}
            </div>
            <div className="row">
              <CopyButton text={link.shortUrl} />
              <RouterLink className="button" to={`/links/${link.code}`}>Statistics</RouterLink>
              {!link.suspended && (
                <>
                  <button onClick={() => setEditing(link)}>Edit</button>
                  <button className="danger" onClick={() => setDeleting(link)}>Delete</button>
                </>
              )}
            </div>
          </li>
        ))}
      </ul>
      {nextBefore && (
        <button disabled={loading} onClick={() => load(nextBefore)}>{loading ? 'Loading…' : 'Load more'}</button>
      )}

      {editing && (
        <EditDialog link={editing} onClose={() => setEditing(null)}
          onSaved={(saved) => {
            setLinks((shown) => shown?.map((link) => (link.code === saved.code ? saved : link)) ?? null);
            setEditing(null);
          }} />
      )}
      {deleting && (
        <DeleteDialog link={deleting} onClose={() => setDeleting(null)}
          onDeleted={() => {
            setLinks((shown) => shown?.filter((link) => link.code !== deleting.code) ?? null);
            setDeleting(null);
          }} />
      )}
    </main>
  );
}

export function Expiry({ at }: { at: string | null }) {
  if (!at) return null;
  return new Date(at) <= new Date()
    ? <> · <strong>Expired {formatDateTime(at)}</strong></>
    : <> · Expires {formatDateTime(at)}</>;
}

function EditDialog({ link, onClose, onSaved }: { link: Link; onClose: () => void; onSaved: (link: Link) => void }) {
  const [longUrl, setLongUrl] = useState(link.longUrl);
  const [expires, setExpires] = useState(toLocalInput(link.expiresAt));
  const { submit, busy, error } = useSubmit(async () =>
    onSaved(await api.updateLink(link.code, { longUrl: withScheme(longUrl), expiresAt: fromLocalInput(expires) })));
  return (
    <Dialog title={`Edit ${withoutScheme(link.shortUrl)}`} onClose={onClose}>
      <form onSubmit={submit}>
        <Field label="Long URL" inputMode="url" required value={longUrl} onChange={(e) => setLongUrl(e.target.value)} />
        <Field label="Expires (optional)" type="datetime-local" hint="Leave empty to never expire"
          value={expires} onChange={(e) => setExpires(e.target.value)} />
        <ErrorMessage>{error}</ErrorMessage>
        <div className="row end">
          <button type="button" onClick={onClose}>Cancel</button>
          <button className="primary" disabled={busy}>{busy ? 'Saving…' : 'Save'}</button>
        </div>
      </form>
    </Dialog>
  );
}

function DeleteDialog({ link, onClose, onDeleted }: { link: Link; onClose: () => void; onDeleted: () => void }) {
  const { submit, busy, error } = useSubmit(async () => {
    await api.deleteLink(link.code);
    onDeleted();
  });
  return (
    <Dialog title="Delete this link?" onClose={onClose}>
      <p><strong>{withoutScheme(link.shortUrl)}</strong> will stop working, and its statistics will be deleted. This cannot be undone.</p>
      <ErrorMessage>{error}</ErrorMessage>
      <div className="row end">
        <button autoFocus onClick={onClose}>Cancel</button>
        <button className="danger solid" disabled={busy} onClick={() => submit()}>{busy ? 'Deleting…' : 'Delete'}</button>
      </div>
    </Dialog>
  );
}
