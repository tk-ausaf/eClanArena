import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth, safeNext } from '../../app/auth';
import { BRAND_NAME } from '../../app/brand';
import { isApiError } from '../../api/client';
import { useSignup, useUsernameAvailable } from '../../api/hooks';
import type { SignupRequest } from '../../api/types';
import { ProblemMessage } from '../../components/ProblemMessage';
import { useDebounced } from '../../components/UserPicker';
import { GoogleButton } from '../LoginPage';

export const USERNAME_RE = /^[a-z0-9_]{3,20}$/;
export const PASSWORD_RE = /^(?=.*\d).{8,}$/;

export function SignupPage() {
  const { me, refresh } = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const next = safeNext(params.get('next'));
  const signup = useSignup();
  const {
    register,
    handleSubmit,
    watch,
    setError,
    formState: { errors },
  } = useForm<SignupRequest>({ mode: 'onBlur' });

  const username = (watch('username') ?? '').toLowerCase();
  const debounced = useDebounced(username, 400);
  const avail = useUsernameAvailable(USERNAME_RE.test(debounced) ? debounced : '');
  const [submitted, setSubmitted] = useState(false);

  useEffect(() => {
    if (avail.data && !avail.data.available && avail.data.username === debounced) {
      setError('username', { type: 'taken', message: "That username's taken. Try another." });
    }
  }, [avail.data, debounced, setError]);

  if (me && !submitted) return <Navigate to={next} replace />;

  const onSubmit = handleSubmit((data) => {
    setSubmitted(true);
    signup.mutate(
      { ...data, username: data.username.toLowerCase() },
      {
        onSuccess: async () => {
          await refresh();
          navigate(`/welcome?next=${encodeURIComponent(next)}`, { replace: true });
        },
        onError: (e) => {
          setSubmitted(false);
          if (isApiError(e)) {
            if (e.code === 'USERNAME_TAKEN') setError('username', { message: "That username's taken. Try another." });
            if (e.code === 'EMAIL_TAKEN') setError('email', { message: 'An account with this email already exists.' });
            for (const f of e.problem?.fields ?? []) {
              if (['displayName', 'username', 'email', 'password'].includes(f.path)) {
                setError(f.path as keyof SignupRequest, { message: f.message ?? f.code });
              }
            }
          }
        },
      },
    );
  });

  return (
    <div className="mx-auto max-w-md">
      <div className="card p-6">
        <h1 className="text-center text-2xl font-extrabold">{BRAND_NAME}</h1>
        <p className="mb-5 text-center text-site-muted">Create your player account</p>
        <GoogleButton />
        <div className="my-4 flex items-center gap-3 text-xs text-site-muted">
          <span className="h-px flex-1 bg-site-border" /> or <span className="h-px flex-1 bg-site-border" />
        </div>
        <form onSubmit={onSubmit} className="space-y-3" noValidate>
          <div>
            <label className="label" htmlFor="displayName">
              Display name
            </label>
            <input id="displayName" className="input" {...register('displayName', { required: 'Enter a display name', maxLength: { value: 40, message: 'Up to 40 characters' } })} />
            {errors.displayName ? <p className="field-error">{errors.displayName.message}</p> : null}
          </div>
          <div>
            <label className="label" htmlFor="username">
              Username
            </label>
            <input
              id="username"
              className="input lowercase"
              autoComplete="username"
              {...register('username', {
                required: 'Choose a username',
                pattern: { value: /^[a-zA-Z0-9_]{3,20}$/, message: '3-20 letters, numbers or underscores' },
              })}
            />
            {errors.username ? (
              <p className="field-error">{errors.username.message}</p>
            ) : avail.data?.available && avail.data.username === username ? (
              <p className="hint text-emerald-700">{username} is available</p>
            ) : null}
          </div>
          <div>
            <label className="label" htmlFor="email">
              Email
            </label>
            <input id="email" type="email" autoComplete="email" className="input" {...register('email', { required: 'Enter your email', pattern: { value: /^\S+@\S+\.\S+$/, message: 'Enter a valid email' } })} />
            {errors.email ? <p className="field-error">{errors.email.message}</p> : null}
          </div>
          <div>
            <label className="label" htmlFor="password">
              Password
            </label>
            <input
              id="password"
              type="password"
              autoComplete="new-password"
              className="input"
              {...register('password', { required: 'Choose a password', pattern: { value: PASSWORD_RE, message: '8+ characters, 1 number' } })}
            />
            {errors.password ? <p className="field-error">{errors.password.message}</p> : <p className="hint">8+ characters, 1 number</p>}
          </div>
          {signup.error && !isApiError(signup.error) ? <ProblemMessage error={signup.error} /> : null}
          {isApiError(signup.error) && !['USERNAME_TAKEN', 'EMAIL_TAKEN', 'VALIDATION_FAILED'].includes(signup.error.code) ? (
            <ProblemMessage error={signup.error} />
          ) : null}
          <button type="submit" className="btn-primary w-full py-2" disabled={signup.isPending}>
            Create account
          </button>
        </form>
        <p className="mt-4 text-center text-sm text-site-muted">
          Already have an account?{' '}
          <Link className="btn-link" to={`/login${params.get('next') ? `?next=${encodeURIComponent(next)}` : ''}`}>
            Log in
          </Link>
        </p>
      </div>
    </div>
  );
}
