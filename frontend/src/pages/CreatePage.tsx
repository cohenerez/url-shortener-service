import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { api, Link } from '../api';
import { CopyButton, ErrorMessage, Field, QrCode, useSubmit } from '../components';
import { fromLocalInput, withoutScheme, withScheme } from '../format';

type Kind = 'link' | 'qr';

export function CreatePage() {
  const [kind, setKind] = useState<Kind>('link');
  const [longUrl, setLongUrl] = useState('');
  const [alias, setAlias] = useState('');
  const [expires, setExpires] = useState('');
  const [created, setCreated] = useState<Link | null>(null);
  const { submit, busy, error } = useSubmit(async () => {
    setCreated(null);
    setCreated(await api.createLink({
      longUrl: withScheme(longUrl),
      customAlias: alias.trim() || undefined,
      expiresAt: fromLocalInput(expires),
    }));
    setLongUrl('');
    setAlias('');
    setExpires('');
  });

  return (
    <main className="narrow">
      <h1 className="center-text">What do you want to create?</h1>
      <div className="segments" role="group" aria-label="What to create">
        <button type="button" aria-pressed={kind === 'link'} onClick={() => setKind('link')}>Short link</button>
        <button type="button" aria-pressed={kind === 'qr'} onClick={() => setKind('qr')}>QR code</button>
      </div>

      <form className="card" onSubmit={submit}>
        <Field label="Long URL" inputMode="url" placeholder="https://example.com/a/long/address" required
          value={longUrl} onChange={(e) => setLongUrl(e.target.value)} />
        <div className="columns">
          <Field label="Custom ending (optional)" placeholder="my-link" pattern="[A-Za-z1-9_\-][A-Za-z0-9_\-]{2,31}"
            title="3 to 32 letters, digits, - or _, not starting with 0"
            hint={`${window.location.host}/${alias.trim() || '…'}`}
            value={alias} onChange={(e) => setAlias(e.target.value)} />
          <Field label="Expires (optional)" type="datetime-local"
            value={expires} onChange={(e) => setExpires(e.target.value)} />
        </div>
        <ErrorMessage>{error}</ErrorMessage>
        <button className="primary" disabled={busy}>
          {busy ? 'Creating…' : kind === 'qr' ? 'Create QR code' : 'Create link'}
        </button>
      </form>

      {created && (
        <section className="card result" aria-live="polite">
          <h2>{kind === 'qr' ? 'Your QR code is ready' : 'Your link is ready'}</h2>
          <div className="row">
            <a className="short" href={created.shortUrl} target="_blank" rel="noreferrer">
              {withoutScheme(created.shortUrl)}
            </a>
            <CopyButton text={created.shortUrl} />
          </div>
          <p className="muted clip">{created.longUrl}</p>
          {kind === 'qr' && <QrCode url={created.shortUrl} code={created.code} />}
          <RouterLink to={`/links/${created.code}`}>View statistics</RouterLink>
        </section>
      )}
    </main>
  );
}
