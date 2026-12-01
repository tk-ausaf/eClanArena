import { Link, useNavigate, useParams } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { formatDate } from '../../app/format';
import { useClaimInvite, useInvite } from '../../api/hooks';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Spinner } from '../../components/ui';

/** Owner invite for a clan registered before its owner had an account. */
export function InviteClaimPage() {
  const { token = '' } = useParams();
  const { me, loading, refresh } = useAuth();
  const invite = useInvite(token);
  const claim = useClaimInvite();
  const navigate = useNavigate();
  const here = encodeURIComponent(`/invite/${token}`);

  if (invite.isPending || loading) return <Spinner />;
  if (invite.isError) return <ProblemMessage error={invite.error} />;
  const inv = invite.data;
  return (
    <div className="mx-auto max-w-md">
      <div className="card p-6 text-center">
        <h1 className="page-title">You're invited to own {inv.clanName}</h1>
        <p className="mt-2 text-sm text-site-muted">This invite expires {formatDate(inv.expiresAt)}.</p>
        {!me ? (
          <div className="mt-5 flex justify-center gap-2">
            <Link to={`/signup?next=${here}`} className="btn-primary">
              Create account
            </Link>
            <Link to={`/login?next=${here}`} className="btn">
              Log in
            </Link>
          </div>
        ) : (
          <>
            <ProblemMessage error={claim.error} className="mt-3" />
            <button
              className="btn-primary mt-5"
              disabled={claim.isPending}
              onClick={() =>
                claim.mutate(token, {
                  onSuccess: async (clan) => {
                    await refresh();
                    navigate(`/${clan.slug}`);
                  },
                })
              }
            >
              Claim ownership as @{me.username}
            </button>
          </>
        )}
      </div>
    </div>
  );
}
