import { useEffect, useState } from 'react';
import { Link as RouterLink, useParams } from 'react-router-dom';
import { Analytics, api, Link, messageOf } from '../api';
import { CopyButton, ErrorMessage, QrCode } from '../components';
import { formatDay, withoutScheme } from '../format';
import { Expiry } from './LinksPage';

export function StatisticsPage() {
  const { code = '' } = useParams();
  const [link, setLink] = useState<Link | null>(null);
  const [stats, setStats] = useState<Analytics | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    let current = true;
    setLink(null);
    setStats(null);
    setError('');
    Promise.all([api.link(code), api.analytics(code)]).then(
      ([loadedLink, loadedStats]) => {
        if (!current) return;
        setLink(loadedLink);
        setStats(loadedStats);
      },
      (e) => current && setError(messageOf(e)),
    );
    return () => {
      current = false;
    };
  }, [code]);

  return (
    <main>
      <p><RouterLink to="/links">← My links</RouterLink></p>
      <ErrorMessage>{error}</ErrorMessage>
      {!link && !error && <p className="muted">Loading…</p>}
      {link && stats && (
        <>
          <div className="row">
            <h1><a className="short" href={link.shortUrl} target="_blank" rel="noreferrer">{withoutScheme(link.shortUrl)}</a></h1>
            <CopyButton text={link.shortUrl} />
          </div>
          <p className="muted clip">{link.longUrl}<Expiry at={link.expiresAt} /></p>
          <section className="card">
            <h2>Clicks, last 30 days</h2>
            <p className="total">{stats.totalClicks.toLocaleString()}</p>
            {stats.totalClicks > 0
              ? <ClicksChart stats={stats} />
              : <p className="muted">No clicks yet. New clicks appear here within a few seconds.</p>}
          </section>
          <div className="columns">
            <section className="card">
              <h2>Top referrers</h2>
              {stats.topReferrers.length === 0 && <p className="muted">Nothing to show yet.</p>}
              <table>
                <tbody>
                  {stats.topReferrers.map(({ referrer, clicks }) => (
                    <tr key={referrer}>
                      <th scope="row">{referrer === 'direct' ? 'Direct or unknown' : referrer}</th>
                      <td>{clicks.toLocaleString()}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </section>
            <section className="card">
              <h2>QR code</h2>
              <QrCode url={link.shortUrl} code={link.code} />
            </section>
          </div>
        </>
      )}
    </main>
  );
}

/** The server leaves out days without clicks. */
function everyDay({ from, to, clicksByDay }: Analytics) {
  const clicks = new Map(clicksByDay.map((entry) => [entry.day, entry.clicks]));
  const days = [];
  for (let time = Date.parse(from); time <= Date.parse(to); time += 86_400_000) {
    const day = new Date(time).toISOString().slice(0, 10);
    days.push({ day, clicks: clicks.get(day) ?? 0 });
  }
  return days;
}

function clicksLabel(clicks: number) {
  return `${clicks.toLocaleString()} ${clicks === 1 ? 'click' : 'clicks'}`;
}

function ClicksChart({ stats }: { stats: Analytics }) {
  const [active, setActive] = useState<number | null>(null);
  const days = everyDay(stats);
  const most = Math.max(...days.map((day) => day.clicks));
  return (
    <>
      <div className="chart" onMouseLeave={() => setActive(null)}>
        <span className="chart-max">{most.toLocaleString()}</span>
        <div className="bars">
          {days.map(({ day, clicks }, index) => (
            <div className="bar" key={day} role="img" aria-label={`${formatDay(day)}: ${clicksLabel(clicks)}`}
              tabIndex={0} onMouseEnter={() => setActive(index)}
              onFocus={() => setActive(index)} onBlur={() => setActive(null)}>
              <div style={{ height: `${(clicks / most) * 100}%` }} />
            </div>
          ))}
          {active !== null && (
            <div className="tooltip" style={{ left: `${Math.min(92, Math.max(8, ((active + 0.5) / days.length) * 100))}%` }}>
              <strong>{clicksLabel(days[active].clicks)}</strong> {formatDay(days[active].day)}
            </div>
          )}
        </div>
        <div className="row spread muted small">
          <span>{formatDay(stats.from)}</span>
          <span>{formatDay(stats.to)} (UTC)</span>
        </div>
      </div>
      <details>
        <summary>Show as a table</summary>
        <table>
          <thead><tr><th scope="col">Day (UTC)</th><th scope="col">Clicks</th></tr></thead>
          <tbody>
            {stats.clicksByDay.map(({ day, clicks }) => (
              <tr key={day}><th scope="row">{formatDay(day)}</th><td>{clicks.toLocaleString()}</td></tr>
            ))}
          </tbody>
        </table>
      </details>
    </>
  );
}
