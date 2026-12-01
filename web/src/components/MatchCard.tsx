import { useState } from 'react';
import { Link } from 'react-router-dom';
import type { Match, UserLite } from '../api/types';
import { formatDateTime } from '../app/format';
import { ApprovalBadge, StatusPill } from './badges';
import { ClanCrest } from './ClanCrest';
import { useDispute } from '../api/hooks';
import { Modal } from './ui';
import { ProblemMessage } from './ProblemMessage';

function name(u: UserLite | null | undefined): string {
  return u ? u.displayName : 'TBD';
}

export function MatchCard({
  match,
  clanSlug,
  tournamentSlug,
  tz,
  showGames = true,
}: {
  match: Match;
  clanSlug: string;
  tournamentSlug: string;
  tz?: string;
  showGames?: boolean;
}) {
  const [disputeOpen, setDisputeOpen] = useState(false);
  const base = `/${clanSlug}/tournaments/${tournamentSlug}/matches/${match.id}`;
  const r = match.result;
  const { lineups, permissions: p } = match;
  const isBye = match.status === 'BYE';
  const bothLineups = lineups.home && lineups.away;

  return (
    <div className="rounded-xl border border-site-border bg-white p-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex min-w-0 flex-1 items-center gap-2">
          {match.home ? <ClanCrest name={match.home.displayName} logoUrl={match.home.logoUrl} size={24} /> : null}
          <span className="truncate font-semibold">{match.home?.displayName ?? 'TBD'}</span>
        </div>
        <div className="shrink-0 px-2 text-center font-bold tabular-nums">
          {r ? `${r.homeScore} - ${r.awayScore}` : isBye ? 'bye' : 'vs'}
        </div>
        <div className="flex min-w-0 flex-1 items-center justify-end gap-2 text-right">
          <span className="truncate font-semibold">{match.away?.displayName ?? (isBye ? '—' : 'TBD')}</span>
          {match.away ? <ClanCrest name={match.away.displayName} logoUrl={match.away.logoUrl} size={24} /> : null}
        </div>
      </div>

      {showGames && match.games.length > 0 ? (
        <ul className="mt-2 space-y-0.5 text-sm">
          {match.games.map((g) => (
            <li key={g.order} className="grid grid-cols-[2rem_1fr_auto_1fr] items-center gap-2">
              <span className="text-xs text-site-muted">{g.decider ? 'Dec' : `G${g.order}`}</span>
              <span className="truncate">{name(g.homePlayer)}</span>
              <span className="tabular-nums">
                {g.homeGoals} - {g.awayGoals}
              </span>
              <span className="truncate text-right">{name(g.awayPlayer)}</span>
            </li>
          ))}
        </ul>
      ) : showGames && bothLineups && lineups.home && lineups.away ? (
        <ul className="mt-2 space-y-0.5 text-sm">
          {lineups.home.starters.map((h, i) => (
            <li key={h.id} className="grid grid-cols-[2rem_1fr_1fr] gap-2">
              <span className="text-xs text-site-muted">G{i + 1}</span>
              <span className="truncate">{h.displayName}</span>
              <span className="truncate text-right">{lineups.away?.starters[i]?.displayName ?? '-'}</span>
            </li>
          ))}
        </ul>
      ) : null}

      {r?.tieBreakNote ? <p className="mt-1 text-xs text-site-muted">Tie break: {r.tieBreakNote}</p> : null}
      {match.dispute ? (
        <p className="mt-1 text-xs text-red-700">
          Disputed by {match.dispute.by.displayName}: “{match.dispute.reason}”
        </p>
      ) : null}

      <div className="mt-2 flex flex-wrap items-center gap-2 text-xs text-site-muted">
        {match.status !== 'COMPLETED' ? <StatusPill status={match.status} /> : null}
        <ApprovalBadge approval={match.approval} />
        {!r && !isBye && match.deadline ? <span>Deadline {formatDateTime(match.deadline, tz)}</span> : null}
        {!r && !isBye && match.home && match.away && match.home.type !== 'PLAYER' ? (
          <span>
            {lineups.homeSubmitted && lineups.awaySubmitted
              ? 'Lineups submitted'
              : lineups.homeSubmitted || lineups.awaySubmitted
                ? 'One lineup submitted'
                : 'Lineups pending'}
          </span>
        ) : null}
        <span className="ml-auto flex flex-wrap gap-2">
          {p.canLineupHome || p.canLineupAway ? (
            <Link className="btn" to={`${base}/lineup`}>
              Lineup
            </Link>
          ) : null}
          {(p.canRecord && !r) || (p.canEdit && r) ? (
            <Link className="btn-clan" to={`${base}/result`}>
              {r ? 'Edit result' : 'Record result'}
            </Link>
          ) : null}
          {p.canDispute ? (
            <button className="btn" onClick={() => setDisputeOpen(true)}>
              Dispute
            </button>
          ) : null}
        </span>
      </div>
      <DisputeDialog matchId={match.id} open={disputeOpen} onClose={() => setDisputeOpen(false)} />
    </div>
  );
}

function DisputeDialog({ matchId, open, onClose }: { matchId: string; open: boolean; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const m = useDispute();
  return (
    <Modal open={open} onClose={onClose} title="Dispute result">
      <p className="mb-2 text-sm text-site-muted">The super admin reviews disputed results before they are approved.</p>
      <textarea className="input h-24" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="What's wrong with this result?" />
      <ProblemMessage error={m.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-danger"
          disabled={reason.trim().length < 5 || m.isPending}
          onClick={() => m.mutate({ matchId, reason: reason.trim() }, { onSuccess: onClose })}
        >
          Raise dispute
        </button>
      </div>
    </Modal>
  );
}
