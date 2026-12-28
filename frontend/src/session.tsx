import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { Account, api, ApiError, messageOf, setSessionEndHandler } from './api';

interface Session {
  account: Account | null;
  setAccount: (account: Account | null) => void;
}

const SessionContext = createContext<Session | null>(null);

export function useSession() {
  const session = useContext(SessionContext);
  if (!session) throw new Error('useSession must be used inside SessionProvider');
  return session;
}

/** Finds out who is logged in before showing anything. */
export function SessionProvider({ children }: { children: ReactNode }) {
  const [account, setAccount] = useState<Account | null>(null);
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading');
  const [error, setError] = useState('');

  const load = useCallback(() => {
    setState('loading');
    api.account().then(
      (loaded) => {
        setAccount(loaded);
        setState('ready');
      },
      (e) => {
        if (e instanceof ApiError && e.status === 401) {
          setState('ready');
        } else {
          setError(messageOf(e));
          setState('failed');
        }
      },
    );
  }, []);

  useEffect(() => {
    setSessionEndHandler(() => setAccount(null));
    load();
  }, [load]);

  if (state === 'loading') return <p className="center muted">Loading…</p>;
  if (state === 'failed') {
    return (
      <div className="center">
        <p>{error}</p>
        <button className="primary" onClick={load}>Try again</button>
      </div>
    );
  }
  return <SessionContext value={{ account, setAccount }}>{children}</SessionContext>;
}
