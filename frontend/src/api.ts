export interface Account {
  name: string;
  email: string | null;
  admin: boolean;
}

export interface Link {
  shortUrl: string;
  code: string;
  longUrl: string;
  createdAt: string;
  expiresAt: string | null;
  suspended: boolean;
}

export interface LinkPage {
  items: Link[];
  nextBefore: number | null;
}

export interface Analytics {
  code: string;
  from: string;
  to: string;
  totalClicks: number;
  clicksByDay: { day: string; clicks: number }[];
  topReferrers: { referrer: string; clicks: number }[];
}

export const REASONS = {
  PHISHING: 'Phishing or scam',
  MALWARE: 'Malware',
  SPAM: 'Spam',
  OTHER: 'Something else',
};

export type ReportReason = keyof typeof REASONS;

export interface ReportedLink {
  url: Link;
  reports: { reason: ReportReason; details: string | null; createdAt: string }[];
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message);
  }
}

let onSessionEnd = () => {};

/** Called when a request shows that the user is no longer logged in. */
export function setSessionEndHandler(handler: () => void) {
  onSessionEnd = handler;
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/api/v1${path}`, {
      method,
      headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Check your connection and try again.');
  }
  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/auth/')) {
      onSessionEnd();
    }
    const problem = await response.json().catch(() => null);
    throw new ApiError(response.status, problem?.detail ?? 'Something went wrong. Please try again.');
  }
  const text = await response.text();
  return text.trim() ? (JSON.parse(text) as T) : (undefined as T);
}

const link = (code: string) => `/urls/${encodeURIComponent(code)}`;
const blockedDomain = (domain: string) => `/admin/blocked-domains/${encodeURIComponent(domain)}`;

export const api = {
  account: () => request<Account>('GET', '/account'),
  updateAccount: (profile: { name: string; email: string; currentPassword?: string }) =>
    request<Account>('PUT', '/account', profile),
  signUp: (name: string, email: string, password: string) =>
    request<Account>('POST', '/auth/signup', { name, email, password }),
  logIn: (email: string, password: string) => request<Account>('POST', '/auth/login', { email, password }),
  logOut: () => request<void>('POST', '/auth/logout'),

  createLink: (values: { longUrl: string; customAlias?: string; expiresAt?: string }) =>
    request<Link>('POST', '/urls', values),
  links: (before?: number | null) => request<LinkPage>('GET', before ? `/urls?before=${before}` : '/urls'),
  link: (code: string) => request<Link>('GET', link(code)),
  updateLink: (code: string, values: { longUrl: string; expiresAt?: string }) =>
    request<Link>('PUT', link(code), values),
  deleteLink: (code: string) => request<void>('DELETE', link(code)),
  analytics: (code: string) => request<Analytics>('GET', `${link(code)}/analytics`),

  report: (values: { code: string; reason: ReportReason; details?: string }) =>
    request<void>('POST', '/reports', values),

  reportedLinks: () => request<ReportedLink[]>('GET', '/admin/reports'),
  suspendedLinks: () => request<Link[]>('GET', '/admin/suspended-urls'),
  blockedDomains: () => request<string[]>('GET', '/admin/blocked-domains'),
  dismissReports: (code: string) => request<void>('DELETE', `/admin${link(code)}/reports`),
  suspend: (code: string) => request<void>('PUT', `/admin${link(code)}/suspension`),
  restore: (code: string) => request<void>('DELETE', `/admin${link(code)}/suspension`),
  block: (domain: string) => request<void>('PUT', blockedDomain(domain)),
  unblock: (domain: string) => request<void>('DELETE', blockedDomain(domain)),
};

export function messageOf(error: unknown) {
  return error instanceof Error ? error.message : 'Something went wrong. Please try again.';
}
