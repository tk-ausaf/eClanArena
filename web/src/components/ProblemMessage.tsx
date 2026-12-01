import { isApiError } from '../api/client';

const FRIENDLY: Record<string, string> = {
  PLAYER_USED_TWICE: 'Each player can play only one game per match.',
  PLAYER_NOT_ON_ROSTER: "A selected player isn't on this entry's roster.",
  PLAYER_IN_TWO_ENTRIES: 'A player is on the rosters of two entries in this tournament.',
  VERSION_CONFLICT: 'Someone else changed this in the meantime. Reload and try again.',
  NEXT_ROUND_PLAYED: 'The next round already has a result, so this result is locked.',
  RATE_LIMITED: 'Too many attempts. Wait a few minutes and try again.',
  EMAIL_NOT_VERIFIED: 'Verify your email address first (check your inbox).',
  FORBIDDEN: "You don't have permission to do that.",
};

/** Renders an API error (problem+json) or any thrown error as an inline alert. */
export function ProblemMessage({ error, className = '' }: { error: unknown; className?: string }) {
  if (!error) return null;
  let text = 'Something went wrong. Try again.';
  if (isApiError(error)) {
    text = error.problem?.detail || FRIENDLY[error.code] || error.message;
    if (error.status >= 500) text = 'The server had a problem. Try again in a moment.';
  } else if (error instanceof Error && error.message) {
    text = error.message;
  }
  return (
    <div role="alert" className={`rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800 ${className}`}>
      {text}
    </div>
  );
}

export function NotFoundBlock({ what = 'page' }: { what?: string }) {
  return (
    <div className="py-16 text-center">
      <div className="text-5xl font-bold text-site-muted">404</div>
      <p className="mt-2 text-site-muted">We couldn't find that {what}.</p>
      <a href="/" className="btn-link mt-4 inline-block">
        Go home
      </a>
    </div>
  );
}
