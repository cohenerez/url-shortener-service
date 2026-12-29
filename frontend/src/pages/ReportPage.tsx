import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { api, REASONS, ReportReason } from '../api';
import { ErrorMessage, Field, useSubmit } from '../components';
import { codeOf } from '../format';
import { AuthCard } from './AuthPages';

/** Open to everyone, without a login. */
export function ReportPage() {
  const [link, setLink] = useState('');
  const [reason, setReason] = useState<ReportReason | ''>('');
  const [details, setDetails] = useState('');
  const [sent, setSent] = useState(false);
  const { submit, busy, error } = useSubmit(async () => {
    if (!reason) return;
    await api.report({ code: codeOf(link), reason, details: details.trim() || undefined });
    setSent(true);
  });

  if (sent) {
    return (
      <AuthCard title="Thank you">
        <p role="status">We will check this link, and disable it if it is harmful.</p>
        <RouterLink to="/">Back to the site</RouterLink>
      </AuthCard>
    );
  }
  return (
    <AuthCard title="Report a suspicious link">
      <form onSubmit={submit}>
        <Field label="Short link" placeholder={`${window.location.host}/abc123`} required autoFocus
          value={link} onChange={(e) => setLink(e.target.value)} />
        <label className="field">
          <span>What is wrong with it?</span>
          <select required value={reason} onChange={(e) => setReason(e.target.value as ReportReason)}>
            <option value="" disabled>Choose…</option>
            {Object.entries(REASONS).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        <label className="field">
          <span>Details (optional)</span>
          <textarea rows={4} maxLength={500} value={details} onChange={(e) => setDetails(e.target.value)} />
        </label>
        <ErrorMessage>{error}</ErrorMessage>
        <button className="primary wide" disabled={busy}>{busy ? 'Sending…' : 'Send report'}</button>
      </form>
      <p className="muted"><RouterLink to="/">Back to the site</RouterLink></p>
    </AuthCard>
  );
}
