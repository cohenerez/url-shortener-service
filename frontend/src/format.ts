/** Lets people type "example.com" without the scheme. */
export function withScheme(url: string) {
  const trimmed = url.trim();
  return /^[a-z][a-z0-9+.-]*:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
}

export function withoutScheme(url: string) {
  return url.replace(/^https?:\/\//, '');
}

/** The same rule as in the backend. */
const CODE_PATTERN = /^[A-Za-z0-9_-]{3,32}$/;

/** Takes a whole short link or only its ending. */
export function codeOf(link: string) {
  let code = link.trim();
  if (code.includes('/')) {
    const address = withScheme(code);
    if (!URL.canParse(address) || new URL(address).hostname !== window.location.hostname) {
      throw new Error('This is not one of our links.');
    }
    code = new URL(address).pathname.replace(/^\/|\/$/g, '');
  }
  if (!CODE_PATTERN.test(code)) {
    throw new Error('Enter a short link, or only its ending: 3 to 32 letters, digits, - or _.');
  }
  return code;
}

/** Takes the name of a website or any address on it. */
export function hostOf(website: string) {
  const address = withScheme(website);
  return URL.canParse(address) ? new URL(address).hostname : website.trim();
}

export function formatDate(iso: string) {
  return new Date(iso).toLocaleDateString(undefined, { dateStyle: 'medium' });
}

export function formatDateTime(iso: string) {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}

/** Statistics are per UTC day, so the day must not shift with the visitor's time zone. */
export function formatDay(day: string) {
  return new Date(`${day}T00:00:00Z`).toLocaleDateString(undefined, {
    month: 'short', day: 'numeric', timeZone: 'UTC',
  });
}

/** Converts to and from the value of a datetime-local input, which is in local time. */
export function toLocalInput(iso: string | null) {
  if (!iso) return '';
  const date = new Date(iso);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

export function fromLocalInput(value: string) {
  return value ? new Date(value).toISOString() : undefined;
}
