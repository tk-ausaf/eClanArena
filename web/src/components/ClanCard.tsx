import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../app/auth';
import { useWithdrawJoinRequest } from '../api/hooks';
import type { ClanSummary } from '../api/types';
import { ClanCrest } from './ClanCrest';
import { JoinRequestDialog } from './JoinRequestDialog';

export function ClanCard({ clan }: { clan: ClanSummary }) {
  const { me } = useAuth();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const withdraw = useWithdrawJoinRequest();
  const rel = clan.myRelation ?? 'NONE';

  return (
    <div className="overflow-hidden rounded-xl border border-site-border bg-white shadow-sm">
      <div className="h-2" style={{ background: clan.theme.primary }} />
      <div className="p-3">
        <Link to={`/${clan.slug}`} className="flex items-center gap-2">
          <ClanCrest name={clan.name} logoUrl={clan.logoUrl} theme={clan.theme} size={36} />
          <span className="truncate font-semibold hover:underline">{clan.name}</span>
        </Link>
        <p className="mt-1 text-xs text-site-muted">
          {clan.memberCount} members · Elo {Math.round(clan.elo)}
        </p>
        <div className="mt-2">
          {rel === 'MEMBER' ? (
            <Link to={`/${clan.slug}`} className="btn w-full">
              Open
            </Link>
          ) : rel === 'PENDING' ? (
            <div className="flex items-center gap-2">
              <span className="btn flex-1 cursor-default">Request pending</span>
              {clan.myRequestId ? (
                <button
                  className="text-xs text-site-muted underline"
                  onClick={() => withdraw.mutate({ slug: clan.slug, id: clan.myRequestId as string })}
                  disabled={withdraw.isPending}
                >
                  Withdraw
                </button>
              ) : null}
            </div>
          ) : clan.joinPolicy === 'INVITE_ONLY' ? (
            <span className="btn w-full cursor-default text-site-muted">Invite only</span>
          ) : (
            <button
              className="btn w-full"
              onClick={() => (me ? setOpen(true) : navigate(`/login?next=${encodeURIComponent('/' + clan.slug)}`))}
            >
              Request to join
            </button>
          )}
        </div>
      </div>
      <JoinRequestDialog clanSlug={clan.slug} clanName={clan.name} open={open} onClose={() => setOpen(false)} />
    </div>
  );
}
