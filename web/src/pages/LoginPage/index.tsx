import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { safeNext, useAuth } from '../../app/auth';
import { BRAND_NAME } from '../../app/brand';
import { API_BASE } from '../../api/client';
import { useAuthConfig, useLogin } from '../../api/hooks';
import type { LoginRequest } from '../../api/types';
import { ProblemMessage } from '../../components/ProblemMessage';

/** Full-page navigation into the API's Google OAuth2 flow; the API redirects back afterwards. */
export function GoogleButton() {
  const cfg = useAuthConfig();
  const [params] = useSearchParams();
  if (!cfg.data?.googleEnabled) return null;
  const next = safeNext(params.get('next'));
  return (
    <a href={`${API_BASE}/auth/oauth2/google?next=${encodeURIComponent(next)}`} className="btn w-full py-2">
      <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden>
        <path fill="#EA4335" d="M24 9.5c3.5 0 6.6 1.2 9 3.6l6.7-6.7C35.6 2.5 30.2 0 24 0 14.6 0 6.6 5.4 2.7 13.2l7.8 6.1C12.4 13.4 17.7 9.5 24 9.5z" />
        <path fill="#4285F4" d="M46.5 24.5c0-1.6-.1-3.1-.4-4.5H24v9h12.7c-.6 3-2.3 5.5-4.8 7.2l7.5 5.8c4.4-4 7.1-10 7.1-17.5z" />
        <path fill="#FBBC05" d="M10.5 28.7A14.5 14.5 0 0 1 9.5 24c0-1.6.3-3.2.8-4.7l-7.8-6.1A24 24 0 0 0 0 24c0 3.9.9 7.5 2.6 10.8l7.9-6.1z" />
        <path fill="#34A853" d="M24 48c6.5 0 11.9-2.1 15.9-5.8l-7.5-5.8c-2.1 1.4-4.8 2.3-8.4 2.3-6.3 0-11.6-3.9-13.5-9.8l-7.9 6.1C6.5 42.6 14.6 48 24 48z" />
      </svg>
      Continue with Google
    </a>
  );
}

export function LoginPage() {
  const { me, refresh } = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const login = useLogin();
  const [done, setDone] = useState(false);
  const { register, handleSubmit, formState: { errors } } = useForm<LoginRequest>({ defaultValues: { rememberMe: true } });

  if (me && !done) return <Navigate to={next} replace />;

  const onSubmit = handleSubmit((data) =>
    login.mutate(data, {
      onSuccess: async (user) => {
        setDone(true);
        await refresh();
        navigate(user.profileCompleted ? next : `/welcome?next=${encodeURIComponent(next)}`, { replace: true });
      },
    }),
  );

  return (
    <div className="mx-auto max-w-md">
      <div className="card p-6">
        <h1 className="text-center text-2xl font-extrabold">{BRAND_NAME}</h1>
        <p className="mb-5 text-center text-site-muted">Welcome back</p>
        <GoogleButton />
        <div className="my-4 flex items-center gap-3 text-xs text-site-muted">
          <span className="h-px flex-1 bg-site-border" /> or <span className="h-px flex-1 bg-site-border" />
        </div>
        <form onSubmit={onSubmit} className="space-y-3" noValidate>
          <div>
            <label className="label" htmlFor="login">
              Email or username
            </label>
            <input id="login" className="input" autoComplete="username" {...register('login', { required: 'Enter your email or username' })} />
            {errors.login ? <p className="field-error">{errors.login.message}</p> : null}
          </div>
          <div>
            <label className="label" htmlFor="password">
              Password
            </label>
            <input id="password" type="password" autoComplete="current-password" className="input" {...register('password', { required: 'Enter your password' })} />
            {errors.password ? <p className="field-error">{errors.password.message}</p> : null}
          </div>
          <div className="flex items-center justify-between text-sm">
            <label className="flex items-center gap-2">
              <input type="checkbox" {...register('rememberMe')} /> Keep me logged in
            </label>
            <Link to="/reset-password" className="btn-link">
              Forgot password?
            </Link>
          </div>
          <ProblemMessage error={login.error} />
          <button type="submit" className="btn-primary w-full py-2" disabled={login.isPending}>
            Log in
          </button>
        </form>
        <p className="mt-4 text-center text-sm text-site-muted">
          New here?{' '}
          <Link className="btn-link" to={`/signup${params.get('next') ? `?next=${encodeURIComponent(next)}` : ''}`}>
            Create an account
          </Link>
        </p>
      </div>
    </div>
  );
}
