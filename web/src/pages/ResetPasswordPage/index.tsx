import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { usePasswordResetConfirm, usePasswordResetRequest } from '../../api/hooks';
import { ProblemMessage } from '../../components/ProblemMessage';
import { PASSWORD_RE } from '../SignupPage';

/** /reset-password asks for an email; /reset-password?token=… sets the new password. */
export function ResetPasswordPage() {
  const [params] = useSearchParams();
  const token = params.get('token');
  return <div className="mx-auto max-w-md">{token ? <ConfirmForm token={token} /> : <RequestForm />}</div>;
}

function RequestForm() {
  const [email, setEmail] = useState('');
  const m = usePasswordResetRequest();
  if (m.isSuccess) {
    return (
      <div className="card p-6 text-center">
        <h1 className="page-title">Check your inbox</h1>
        <p className="mt-2 text-sm text-site-muted">If an account exists for that email, we sent a reset link. It expires in an hour.</p>
        <Link to="/login" className="btn-link mt-4 inline-block">
          Back to log in
        </Link>
      </div>
    );
  }
  return (
    <form
      className="card space-y-3 p-6"
      onSubmit={(e) => {
        e.preventDefault();
        m.mutate(email.trim());
      }}
    >
      <h1 className="page-title">Reset your password</h1>
      <label className="block">
        <span className="label">Email</span>
        <input className="input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" />
      </label>
      <ProblemMessage error={m.error} />
      <button className="btn-primary w-full py-2" disabled={m.isPending || !email.includes('@')}>
        Send reset link
      </button>
    </form>
  );
}

function ConfirmForm({ token }: { token: string }) {
  const [pw, setPw] = useState('');
  const m = usePasswordResetConfirm();
  if (m.isSuccess) {
    return (
      <div className="card p-6 text-center">
        <h1 className="page-title">Password updated</h1>
        <Link to="/login" className="btn-primary mt-4 inline-flex">
          Log in
        </Link>
      </div>
    );
  }
  return (
    <form
      className="card space-y-3 p-6"
      onSubmit={(e) => {
        e.preventDefault();
        m.mutate({ token, password: pw });
      }}
    >
      <h1 className="page-title">Choose a new password</h1>
      <input className="input" type="password" autoComplete="new-password" value={pw} onChange={(e) => setPw(e.target.value)} aria-label="New password" />
      <p className="hint">8+ characters, 1 number</p>
      <ProblemMessage error={m.error} />
      <button className="btn-primary w-full py-2" disabled={m.isPending || !PASSWORD_RE.test(pw)}>
        Save password
      </button>
    </form>
  );
}
