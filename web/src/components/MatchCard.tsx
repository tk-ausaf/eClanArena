import { useState } from 'react';
import { Link } from 'react-router-dom';
import type { Match, Side, UserLite } from '../api/types';
import { formatDateTime, fromLocalInput, toLocalInput } from '../app/format';
import { ApprovalBadge, StatusPill } from './badges';
import { ClanCrest } from './ClanCrest';
import { useDispute, useScheduleMatch, useSettleDispute, useVoidMatch } from '../api/hooks';
import { Modal } from './ui';
import { ProblemMessage } from './ProblemMessage';

function name(u: UserLite | null | undefined): string {
  return u ? u.displayName : 'TBD';
}

type Dialog = 'dispute' | 'settle' | 'void' | 'schedule' | null;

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
  const [dialog, setDialog] = useState<Dialog>(null);
  const close = () => setDialog(null);
  const base = `/${clanSlug}/tournaments/${tournamentSlug}/matches/${match.id}`;
  const r = match.result;
  const { lineups, permissions: p } = match;
  const isBye = match.status === 'BYE';
  const isVoid = match.status === 'VOID';
  const bothLineups = lineups.home && lineups.away;
  const showScore = r && !isVoid;
  const d = match.dispute;

  return (
    <div className="rounded-xl border border-site-border bg-white p-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex min-w-0 flex-1 items-center gap-2">
          {match.home ? <ClanCrest name={match.home.displayName} logoUrl={match.home.logoUrl} size={24} /> : null}
          <span className="truncate font-semibold">{match.home?.displayName ?? 'TBD'}</span>
        </div>
        <div className="shrink-0 px-2 text-center font-bold tabular-nums">
          {showScore ? `${r.homeScore} - ${r.awayScore}` : isBye ? 'bye' : isVoid ? 'void' : 'vs'}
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

      {r?.tieBreakNote && !isVoid ? <p className="mt-1 text-xs text-site-muted">Tie break: {r.tieBreakNote}</p> : null}
      {isVoid && match.voided ? (
        <p className="mt-1 text-xs text-site-muted">
          Voided{match.voided.by ? ` by ${match.voided.by.displayName}` : ''}: “{match.voided.reason}”
          {r?.winnerEntryId ? ` · ${r.winner === 'HOME' ? match.home?.displayName : match.away?.displayName} go through` : ''}
        </p>
      ) : null}
      {d ? (
        <p className={`mt-1 text-xs ${d.settledAt ? 'text-site-muted' : 'text-red-700'}`}>
          Disputed by {d.by.displayName}: “{d.reason}”
          {d.settledAt
            ? ` · Host ${d.settlement === 'CORRECTED' ? 'corrected the result' : 'kept the result'}${d.settledBy ? ` (${d.settledBy.displayName})` : ''}: “${d.settlementNote ?? ''}”`
            : ' · Waiting for the tournament host to settle it'}
        </p>
      ) : null}

      <div className="mt-2 flex flex-wrap items-center gap-2 text-xs text-site-muted">
        {match.status !== 'COMPLETED' ? <StatusPill status={match.status} /> : null}
        {!isVoid ? <ApprovalBadge approval={match.approval} /> : null}
        {!r && !isBye && !isVoid && match.scheduledAt ? (
          <span className="font-semibold text-site-text">Kick-off {formatDateTime(match.scheduledAt, tz)}</span>
        ) : null}
        {!r && !isBye && !isVoid && match.deadline ? <span>Deadline {formatDateTime(match.deadline, tz)}</span> : null}
        {!r && !isBye && !isVoid && match.home && match.away && match.home.type !== 'PLAYER' ? (
          <span>
            {lineups.homeSubmitted && lineups.awaySubmitted
              ? 'Lineups submitted'
              : lineups.homeSubmitted || lineups.awaySubmitted
                ? 'One lineup submitted'
                : 'Lineups pending'}
          </span>
        ) : null}
        <span className="ml-auto flex flex-wrap gap-2">
          {p.canSchedule ? (
            <button className="btn" onClick={() => setDialog('schedule')}>
              {match.scheduledAt ? 'Change kick-off' : 'Set kick-off'}
            </button>
          ) : null}
          {p.canLineupHome || p.canLineupAway ? (
            <Link className="btn" to={`${base}/lineup`}>
              Lineup
            </Link>
          ) : null}
          {(p.canRecord && !r) || (p.canEdit && r && !isVoid) ? (
            <Link className="btn-clan" to={`${base}/result`}>
              {r ? 'Edit result' : 'Record result'}
            </Link>
          ) : null}
          {p.canSettle ? (
            <button className="btn-primary" onClick={() => setDialog('settle')}>
              Settle dispute
            </button>
          ) : null}
          {p.canDispute ? (
            <button className="btn" onClick={() => setDialog('dispute')}>
              Dispute
            </button>
          ) : null}
          {p.canVoid ? (
            <button className="btn" onClick={() => setDialog('void')}>
              Void
            </button>
          ) : null}
        </span>
      </div>
      {dialog === 'dispute' ? <DisputeDialog matchId={match.id} onClose={close} /> : null}
      {dialog === 'settle' ? <SettleDialog match={match} editLink={`${base}/result`} onClose={close} /> : null}
      {dialog === 'void' ? <VoidDialog match={match} onClose={close} /> : null}
      {dialog === 'schedule' ? <ScheduleDialog match={match} tz={tz} onClose={close} /> : null}
    </div>
  );
}

function DisputeDialog({ matchId, onClose }: { matchId: string; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const m = useDispute();
  return (
    <Modal open onClose={onClose} title="Dispute result">
      <p className="mb-2 text-sm text-site-muted">
        The tournament host settles disputes. The result doesn't count for standings or Elo until the super admin approves it.
      </p>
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

/** Host: keep the result as recorded (with a note), or go to the edit page to correct the scores. */
function SettleDialog({ match, editLink, onClose }: { match: Match; editLink: string; onClose: () => void }) {
  const [note, setNote] = useState('');
  const m = useSettleDispute();
  return (
    <Modal open onClose={onClose} title="Settle dispute">
      {match.dispute ? (
        <p className="mb-2 text-sm">
          <b>{match.dispute.by.displayName}</b>: “{match.dispute.reason}”
        </p>
      ) : null}
      <p className="mb-2 text-sm text-site-muted">
        Keep the result as recorded, or correct the scores. Either way it goes back to the super admin for approval.
      </p>
      <textarea className="input h-20" maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} placeholder="Why the result stands, e.g. checked the match screenshots in chat" />
      <ProblemMessage error={m.error} className="mt-2" />
      <div className="mt-3 flex flex-wrap justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <Link className="btn" to={editLink}>
          Correct scores
        </Link>
        <button
          className="btn-primary"
          disabled={note.trim().length < 3 || m.isPending}
          onClick={() => m.mutate({ matchId: match.id, version: match.version, note: note.trim() }, { onSuccess: onClose })}
        >
          Keep result
        </button>
      </div>
    </Modal>
  );
}

function VoidDialog({ match, onClose }: { match: Match; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const knockout = match.stage === 'KNOCKOUT';
  const [advance, setAdvance] = useState<Side | null>(null);
  const m = useVoidMatch();
  const ready = reason.trim().length >= 3 && (!knockout || advance !== null);
  return (
    <Modal open onClose={onClose} title="Void match">
      <p className="mb-2 text-sm text-site-muted">
        {knockout
          ? 'The whole tie is voided and counts nowhere. Pick who goes through to the next round.'
          : "The match counts nowhere: no points, no Elo. Any result already recorded is removed."}
      </p>
      {knockout ? (
        <div className="mb-2 flex flex-wrap gap-4 text-sm">
          <span>Goes through:</span>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={advance === 'HOME'} onChange={() => setAdvance('HOME')} /> {match.home?.displayName ?? 'Home'}
          </label>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={advance === 'AWAY'} onChange={() => setAdvance('AWAY')} /> {match.away?.displayName ?? 'Away'}
          </label>
        </div>
      ) : null}
      <textarea className="input h-20" maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Reason, e.g. neither side turned up" />
      <ProblemMessage error={m.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button
          className="btn-danger"
          disabled={!ready || m.isPending}
          onClick={() => m.mutate({ matchId: match.id, version: match.version, reason: reason.trim(), advance }, { onSuccess: onClose })}
        >
          Void match
        </button>
      </div>
    </Modal>
  );
}

function ScheduleDialog({ match, tz, onClose }: { match: Match; tz?: string; onClose: () => void }) {
  const [value, setValue] = useState(toLocalInput(match.scheduledAt));
  const m = useScheduleMatch();
  const iso = fromLocalInput(value);
  const past = iso !== null && new Date(iso).getTime() < Date.now();
  const save = (scheduledAt: string | null) => m.mutate({ matchId: match.id, version: match.version, scheduledAt }, { onSuccess: onClose });
  return (
    <Modal open onClose={onClose} title="Kick-off time">
      <p className="mb-2 text-sm text-site-muted">
        The time both sides agreed to play, in your local time. Both sides are notified and reminded an hour before.
        {match.deadline ? ` Deadline: ${formatDateTime(match.deadline, tz)}.` : ''}
      </p>
      <input type="datetime-local" className="input" value={value} onChange={(e) => setValue(e.target.value)} />
      {past ? <p className="field-error">Pick a time in the future.</p> : null}
      <ProblemMessage error={m.error} className="mt-2" />
      <div className="mt-3 flex flex-wrap justify-end gap-2">
        {match.scheduledAt ? (
          <button className="btn mr-auto" disabled={m.isPending} onClick={() => save(null)}>
            Clear
          </button>
        ) : null}
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button className="btn-clan" disabled={!iso || past || m.isPending} onClick={() => save(iso)}>
          Save
        </button>
      </div>
    </Modal>
  );
}
