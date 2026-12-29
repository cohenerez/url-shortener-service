import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Link, Navigate, NavLink, Outlet, Route, Routes, useLocation } from 'react-router-dom';
import { api } from './api';
import { ErrorMessage, useSubmit } from './components';
import { AccountPage } from './pages/AccountPage';
import { AdminPage } from './pages/AdminPage';
import { LoginPage, SignUpPage } from './pages/AuthPages';
import { CreatePage } from './pages/CreatePage';
import { LinksPage } from './pages/LinksPage';
import { ReportPage } from './pages/ReportPage';
import { StatisticsPage } from './pages/StatisticsPage';
import { SessionProvider, useSession } from './session';
import './style.css';

/** Pages for logged-in users. Others go to the login page, and come back after it. */
function PrivatePages() {
  const { account, setAccount } = useSession();
  const location = useLocation();
  const { submit: logOut, busy, error } = useSubmit(async () => {
    await api.logOut();
    setAccount(null);
  });
  if (!account) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  return (
    <>
      <header>
        <Link className="logo" to="/"><img src="/app/icon.svg" alt="" width="24" height="24" />Shortener</Link>
        <nav>
          <NavLink to="/" end>Create</NavLink>
          <NavLink to="/links">My links</NavLink>
          <NavLink to="/account">Account</NavLink>
          {account.admin && <NavLink to="/admin">Admin</NavLink>}
        </nav>
        <span className="muted who">{account.name}</span>
        <button disabled={busy} onClick={() => logOut()}>Log out</button>
      </header>
      <ErrorMessage>{error}</ErrorMessage>
      <Outlet />
      <footer><Link to="/report">Report a suspicious link</Link></footer>
    </>
  );
}

function PublicPages() {
  const { account } = useSession();
  const from = useLocation().state?.from;
  return account ? <Navigate to={from ?? '/'} replace /> : <Outlet />;
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter basename="/app">
      <SessionProvider>
        <Routes>
          <Route element={<PublicPages />}>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/signup" element={<SignUpPage />} />
          </Route>
          <Route element={<PrivatePages />}>
            <Route path="/" element={<CreatePage />} />
            <Route path="/links" element={<LinksPage />} />
            <Route path="/links/:code" element={<StatisticsPage />} />
            <Route path="/account" element={<AccountPage />} />
            <Route path="/admin" element={<AdminPage />} />
          </Route>
          <Route path="/report" element={<ReportPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </SessionProvider>
    </BrowserRouter>
  </StrictMode>,
);
