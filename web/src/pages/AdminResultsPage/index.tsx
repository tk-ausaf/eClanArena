import { useState } from 'react';
import { Link } from 'react-router-dom';
import { formatDateTime } from '../../app/format';
import { useAdminResults, useApproveResult } from '../../api/hooks';
import { MatchCard } from '../../components/MatchCard';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { EmptyState, Spinner, Tabs } from '../../components/ui';

type Approval = 'PENDING' | 'DISPUTED' | 'APPROVED';

/**
 * Super admin approval queue. Results count for standings, Elo and tournament progress only once approved here.
 * Disputed results are listed for visibility; the tournament host settles them, which returns them to Pending.
 */
export function AdminResultsPage() {
  const [approval, setApproval] = useState<Approval>('PENDING');
  const [page, setPage] = useState(0);
  const list = useAdminResults(approval, page);
  const approve = useApproveResult();

  return (
    <div>
      <h1 className="page-title">Result approvals</h1>
      <p className="mt-1 text-sm text-site-muted">
        Standings and Elo only count approved results. Oldest first, so ratings replay in the order games were played.
      </p>
      <div className="mt-3">
        <Tabs
          items={[
            { value: 'PENDING', label: 'Awaiting approval' },
            { value: 'DISPUTED', label: 'Disputed (host to settle)' },
            { value: 'APPROVED', label: 'Approved' },
          ]}
          value={approval}
          onChange={(v) => {
            setApproval(v as Approval);
            setPage(0);
          }}
        />
      </div>
      <ProblemMessage error={approve.error} className="mt-3" />
      <div className="mt-3 space-y-3">
        {list.isPending ? (
          <Spinner />
        ) : list.isError ? (
          <ProblemMessage error={list.error} />
        ) : list.data.items.length === 0 ? (
          <EmptyState>Nothing to review.</EmptyState>
        ) : (
          list.data.items.map(({ match, tournament }) => (
            <div key={match.id} className="card">
              <div className="mb-2 flex flex-wrap items-center gap-2 text-sm">
                <Link to={`/${tournament.clanSlug}/tournaments/${tournament.slug}`} className="font-semibold hover:underline">
                  {tournament.name}
                </Link>
                <span className="text-site-muted">
                  {match.roundLabel} · recorded {formatDateTime(match.recordedAt)}
                </span>
                {match.permissions.canApprove ? (
                  <button className="btn-primary ml-auto" disabled={approve.isPending} onClick={() => approve.mutate(match.id)}>
                    Approve
                  </button>
                ) : approval === 'DISPUTED' ? (
                  <span className="ml-auto text-xs text-site-muted">Waiting for the host to settle</span>
                ) : null}
              </div>
              <MatchCard match={match} clanSlug={tournament.clanSlug} tournamentSlug={tournament.slug} />
            </div>
          ))
        )}
      </div>
      {list.data ? <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} /> : null}
    </div>
  );
}
