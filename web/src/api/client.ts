import type { Problem } from './types';

export const API_BASE = '/api/v1';
const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-CSRF-Token';

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly problem: Problem | null;

  constructor(status: number, problem: Problem | null, fallback: string) {
    super(problem?.detail || problem?.title || fallback);
    this.name = 'ApiError';
    this.status = status;
    this.code = problem?.code ?? (status === 401 ? 'UNAUTHENTICATED' : status === 403 ? 'FORBIDDEN' : status === 404 ? 'NOT_FOUND' : 'ERROR');
    this.problem = problem;
  }

  /** Message for a specific field path, e.g. "games[2].homePlayerId" or "username". */
  fieldError(path: string): string | undefined {
    const f = this.problem?.fields?.find((x) => x.path === path);
    return f ? f.message ?? f.code : undefined;
  }
}

export function isApiError(e: unknown): e is ApiError {
  return e instanceof ApiError;
}

function readCookie(name: string): string | null {
  const match = document.cookie.split('; ').find((c) => c.startsWith(`${name}=`));
  return match ? decodeURIComponent(match.slice(name.length + 1)) : null;
}

export function newIdempotencyKey(): string {
  const c = globalThis.crypto as Crypto | undefined;
  if (c && typeof c.randomUUID === 'function') return c.randomUUID();
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (ch) => {
    const r = (Math.random() * 16) | 0;
    return (ch === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

let csrfPromise: Promise<void> | null = null;

/** Ensures the XSRF-TOKEN cookie exists. Called at app start and lazily before writes. */
export function ensureCsrf(force = false): Promise<void> {
  if (!force && readCookie(CSRF_COOKIE)) return Promise.resolve();
  if (!csrfPromise || force) {
    csrfPromise = fetch(`${API_BASE}/auth/csrf`, { credentials: 'include' })
      .then(() => undefined)
      .catch(() => {
        csrfPromise = null;
      });
  }
  return csrfPromise;
}

let refreshPromise: Promise<boolean> | null = null;

function refreshSession(): Promise<boolean> {
  if (!refreshPromise) {
    refreshPromise = (async () => {
      await ensureCsrf();
      const headers: Record<string, string> = {};
      const token = readCookie(CSRF_COOKIE);
      if (token) headers[CSRF_HEADER] = token;
      try {
        const res = await fetch(`${API_BASE}/auth/refresh`, { method: 'POST', credentials: 'include', headers });
        return res.ok;
      } catch {
        return false;
      }
    })().finally(() => {
      // allow a new refresh attempt after this one settles
      setTimeout(() => {
        refreshPromise = null;
      }, 0);
    });
  }
  return refreshPromise;
}

export type QueryValue = string | number | boolean | null | undefined;

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  query?: Record<string, QueryValue>;
  form?: FormData;
  /** add an Idempotency-Key header (POSTs that create things) */
  idempotent?: boolean;
  /** do not attempt a token refresh on 401 */
  noRefresh?: boolean;
}

export function buildQuery(query?: Record<string, QueryValue>): string {
  if (!query) return '';
  const params = new URLSearchParams();
  for (const [k, v] of Object.entries(query)) {
    if (v === undefined || v === null || v === '') continue;
    params.set(k, String(v));
  }
  const s = params.toString();
  return s ? `?${s}` : '';
}

async function toApiError(res: Response): Promise<ApiError> {
  let problem: Problem | null = null;
  try {
    const text = await res.text();
    if (text) {
      const parsed = JSON.parse(text) as Partial<Problem>;
      if (parsed && typeof parsed === 'object') {
        problem = {
          type: parsed.type ?? 'about:blank',
          title: parsed.title ?? res.statusText,
          status: parsed.status ?? res.status,
          code: (parsed.code ?? 'VALIDATION_FAILED') as Problem['code'],
          detail: parsed.detail ?? parsed.title ?? res.statusText,
          fields: parsed.fields,
        };
      }
    }
  } catch {
    /* non-JSON body */
  }
  return new ApiError(res.status, problem, res.statusText || `Request failed (${res.status})`);
}

export async function api<T>(path: string, opts: RequestOptions = {}): Promise<T> {
  const method = opts.method ?? (opts.body !== undefined || opts.form ? 'POST' : 'GET');
  const url = `${API_BASE}${path}${buildQuery(opts.query)}`;
  const idemKey = opts.idempotent ? newIdempotencyKey() : null;
  if (method !== 'GET') await ensureCsrf();

  const doFetch = (): Promise<Response> => {
    const headers: Record<string, string> = { Accept: 'application/json, application/problem+json' };
    let body: BodyInit | undefined;
    if (opts.form) {
      body = opts.form;
    } else if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(opts.body);
    }
    if (method !== 'GET') {
      const token = readCookie(CSRF_COOKIE);
      if (token) headers[CSRF_HEADER] = token;
    }
    if (idemKey) headers['Idempotency-Key'] = idemKey;
    return fetch(url, { method, headers, body, credentials: 'include' });
  };

  let res = await doFetch();
  const isAuthCall = path.startsWith('/auth/');
  if (res.status === 401 && !opts.noRefresh && !isAuthCall) {
    if (await refreshSession()) res = await doFetch();
  } else if (res.status === 403 && method !== 'GET') {
    // CSRF cookie may have rotated; fetch a fresh one and retry once
    const err = await toApiError(res.clone());
    if (err.code !== 'FORBIDDEN' || !err.problem) {
      await ensureCsrf(true);
      res = await doFetch();
    } else {
      throw err;
    }
  }
  if (!res.ok) throw await toApiError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Multipart upload of a single file in field "file". */
export function upload<T>(path: string, file: File): Promise<T> {
  const form = new FormData();
  form.append('file', file);
  return api<T>(path, { method: 'POST', form });
}

/** Human-readable message from any thrown value. */
export function errorMessage(e: unknown): string {
  if (isApiError(e)) return e.message;
  if (e instanceof Error) return e.message;
  return 'Something went wrong.';
}
