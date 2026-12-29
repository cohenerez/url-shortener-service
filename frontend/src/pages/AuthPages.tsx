import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { ErrorMessage, Field, useSubmit } from '../components';
import { useSession } from '../session';

export function AuthCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <main className="auth">
      <p className="logo"><img src="/app/icon.svg" alt="" width="28" height="28" />Shortener</p>
      <div className="card">
        <h1>{title}</h1>
        {children}
      </div>
    </main>
  );
}

export function LoginPage() {
  const { setAccount } = useSession();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const { submit, busy, error } = useSubmit(async () => setAccount(await api.logIn(email.trim(), password)));
  return (
    <AuthCard title="Log in">
      <form onSubmit={submit}>
        <Field label="Email" type="email" autoComplete="email" required autoFocus
          value={email} onChange={(e) => setEmail(e.target.value)} />
        <Field label="Password" type="password" autoComplete="current-password" required
          value={password} onChange={(e) => setPassword(e.target.value)} />
        <ErrorMessage>{error}</ErrorMessage>
        <button className="primary wide" disabled={busy}>{busy ? 'Logging in…' : 'Log in'}</button>
      </form>
      <p className="muted">New here? <Link to="/signup">Create an account</Link></p>
      <p className="muted">Got a suspicious link? <Link to="/report">Report it</Link></p>
    </AuthCard>
  );
}

export function SignUpPage() {
  const { setAccount } = useSession();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const { submit, busy, error } = useSubmit(async () =>
    setAccount(await api.signUp(name.trim(), email.trim(), password)));
  return (
    <AuthCard title="Create an account">
      <form onSubmit={submit}>
        <Field label="Name" autoComplete="name" required maxLength={100} autoFocus
          value={name} onChange={(e) => setName(e.target.value)} />
        <Field label="Email" type="email" autoComplete="email" required maxLength={254}
          value={email} onChange={(e) => setEmail(e.target.value)} />
        <Field label="Password" type="password" autoComplete="new-password" required minLength={8}
          hint="At least 8 characters"
          value={password} onChange={(e) => setPassword(e.target.value)} />
        <ErrorMessage>{error}</ErrorMessage>
        <button className="primary wide" disabled={busy}>{busy ? 'Creating…' : 'Create account'}</button>
      </form>
      <p className="muted">Already have an account? <Link to="/login">Log in</Link></p>
    </AuthCard>
  );
}
