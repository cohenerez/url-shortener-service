export interface Account {
  name: string;
  email: string | null;
}

export interface Link {
  shortUrl: string;
  code: string;
  longUrl: string;
  createdAt: string;
  expiresAt: string | null;
}

export interface LinkPage {
  items: Link[];
  nextBefore: number | null;
}

export interface Analytics {
  from: string;
  to: string;
  totalClicks: number;
  clicksByDay: { day: string; clicks: number }[];
  topReferrers: { referrer: string; clicks: number }[];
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
  return response.status === 204 ? (undefined as T) : response.json();
}

const link = (code: string) => `/urls/${encodeURIComponent(code)}`;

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
};

export function messageOf(error: unknown) {
  return error instanceof Error ? error.message : 'Something went wrong. Please try again.';
}
