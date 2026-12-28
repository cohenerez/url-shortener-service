import { useState } from 'react';
import { api } from '../api';
import { ErrorMessage, Field, useSubmit } from '../components';
import { useSession } from '../session';

export function AccountPage() {
  const { account, setAccount } = useSession();
  const [name, setName] = useState(account?.name ?? '');
  const [email, setEmail] = useState(account?.email ?? '');
  const [currentPassword, setCurrentPassword] = useState('');
  const [saved, setSaved] = useState(false);
  const emailChanged = email.trim().toLowerCase() !== account?.email;
  const { submit, busy, error } = useSubmit(async () => {
    setSaved(false);
    const updated = await api.updateAccount({
      name: name.trim(),
      email: email.trim(),
      currentPassword: emailChanged ? currentPassword : undefined,
    });
    setAccount(updated);
    setName(updated.name);
    setEmail(updated.email ?? '');
    setCurrentPassword('');
    setSaved(true);
  });
  return (
    <main className="narrow">
      <h1>Account</h1>
      <form className="card" onSubmit={submit} onChange={() => setSaved(false)}>
        <Field label="Name" autoComplete="name" required maxLength={100}
          value={name} onChange={(e) => setName(e.target.value)} />
        <Field label="Email" type="email" autoComplete="email" required maxLength={254}
          hint="You use this to log in" value={email} onChange={(e) => setEmail(e.target.value)} />
        {emailChanged && (
          <Field label="Current password" type="password" autoComplete="current-password" required
            hint="Needed to change your email"
            value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} />
        )}
        <ErrorMessage>{error}</ErrorMessage>
        <div className="row">
          <button className="primary" disabled={busy}>{busy ? 'Saving…' : 'Save changes'}</button>
          <span role="status">{saved && 'Saved'}</span>
        </div>
      </form>
    </main>
  );
}
