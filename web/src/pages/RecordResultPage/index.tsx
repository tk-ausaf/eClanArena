import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { useTournamentRoute } from '../../app/useTournamentRoute';
import { isApiError } from '../../api/client';
import { useMatch, useRecordResult, useWalkover } from '../../api/hooks';
import type { EntryRef, Match, Side, Tournament, UserLite } from '../../api/types';
import { ClanCrest } from '../../components/ClanCrest';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Spinner } from '../../components/ui';
import { computeAggregate, resolveOutcome, validateGames, type GameInput } from './aggregate';

function scoreValue(v: string): number | null {
  if (v.trim() === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
}

function initialGames(t: Tournament, m: Match): GameInput[] {
  if (m.games.length > 0) {
    return m.games.map((g) => ({
      homePlayerId: g.homePlayer?.id ?? '',
      awayPlayerId: g.awayPlayer?.id ?? '',
      homeGoals: g.homeGoals,
      awayGoals: g.awayGoals,
      decider: g.decider,
    }));
  }
  const n = t.matchFormat.games || t.matchFormat.starters;
  if (t.participantType === 'PLAYER') {
    return [{ homePlayerId: m.home?.refId ?? '', awayPlayerId: m.away?.refId ?? '', homeGoals: null, awayGoals: null }];
  }
  return Array.from({ length: n }, (_, i) => ({
    homePlayerId: m.lineups.home?.starters[i]?.id ?? '',
    awayPlayerId: m.lineups.away?.starters[i]?.id ?? '',
    homeGoals: null,
    awayGoals: null,
  }));
}

function sideOptions(t: Tournament, m: Match, side: Side): UserLite[] {
  const fromRoster = side === 'HOME' ? m.rosters?.home : m.rosters?.away;
  if (fromRoster && fromRoster.length) return fromRoster;
  const lu = side === 'HOME' ? m.lineups.home : m.lineups.away;
  const list = lu ? [...lu.starters, ...lu.subs] : [];
  if (list.length === 0 && t.participantType === 'PLAYER') {
    const e = side === 'HOME' ? m.home : m.away;
    if (e) return [{ id: e.refId, username: '', displayName: e.displayName, avatarUrl: null, elo: 0, provisional: false }];
  }
  return list;
}

/** T6 */
export function RecordResultPage() {
  const { tq, base, matchId } = useTournamentRoute();
  const mq = useMatch(matchId);
  if (tq.isPending || mq.isPending) return <Spinner />;
  if (tq.isError) return <ProblemMessage error={tq.error} />;
  if (mq.isError) return <ProblemMessage error={mq.error} />;
  const m = mq.data;
  if (!(m.permissions.canRecord || m.permissions.canEdit)) {
    return <ProblemMessage error={new Error('Only tournament hosts or the captains of these sides can record this result.')} />;
  }
  if (!m.home || !m.away) return <ProblemMessage error={new Error('Both sides must be known before a result can be recorded.')} />;
  return <ResultForm key={`${m.id}-${m.version}`} t={tq.data} m={m} base={base} />;
}

function ResultForm({ t, m, base }: { t: Tournament; m: Match; base: string }) {
  const navigate = useNavigate();
  const { me, isSuperAdmin } = useAuth();
  const record = useRecordResult(m.id);
  const walkover = useWalkover(m.id);
  // the parent only renders this form when both sides are known
  const home = m.home as EntryRef;
  const away = m.away as EntryRef;
  const single = t.participantType === 'PLAYER';
  const isEdit = !!m.result;
  const disputed = m.approval === 'DISPUTED';
  const knockout = m.stage === 'KNOCKOUT';
  const tieBreakApplies = knockout && (t.matchFormat.legs === 1 || m.leg === 2);

  const start = useMemo(() => initialGames(t, m), [t, m]);
  const [games, setGames] = useState<GameInput[]>(start.filter((g) => !g.decider));
  const [decider, setDecider] = useState<GameInput | null>(start.find((g) => g.decider) ?? null);
  const [tieWinner, setTieWinner] = useState<Side | null>(m.result?.decidedBy === 'HOST_DECIDES' && m.result.winner !== 'DRAW' ? (m.result.winner as Side | null) : null);
  const [tieNote, setTieNote] = useState(m.result?.tieBreakNote ?? '');
  const [editReason, setEditReason] = useState('');
  const [isWalkover, setIsWalkover] = useState(false);
  const [woWinner, setWoWinner] = useState<Side>('HOME');
  const [override, setOverride] = useState(false);
  const [tried, setTried] = useState(false);

  const homeOpts = sideOptions(t, m, 'HOME');
  const awayOpts = sideOptions(t, m, 'AWAY');
  const agg = computeAggregate(games, t.matchFormat.decideBy);
  const outcome = resolveOutcome(agg, {
    decideBy: t.matchFormat.decideBy,
    knockout: tieBreakApplies,
    tieBreak: t.matchFormat.tieBreak,
    decider,
    tieBreakWinner: tieWinner,
  });
  const level = agg.complete && agg.homeScore === agg.awayScore;
  const showTieBreak = tieBreakApplies && level && !(t.matchFormat.tieBreak === 'GOAL_AGGREGATE' && agg.homeGoals !== agg.awayGoals);
  const allowDecider = showTieBreak && t.matchFormat.tieBreak !== 'HOST_DECIDES';
  const allowPick = showTieBreak && t.matchFormat.tieBreak !== 'DECIDER_GAME';

  useEffect(() => {
    if (!showTieBreak) {
      setDecider(null);
    }
  }, [showTieBreak]);

  const allGames = decider ? [...games, { ...decider, decider: true }] : games;
  const validation = validateGames(allGames);
  const needsNote = outcome.by === 'HOST_DECIDES' && tieNote.trim().length < 3;
  const needsReason = isEdit && editReason.trim().length < 3;
  const unresolved = tieBreakApplies && outcome.winner === 'UNRESOLVED' && agg.complete;
  const nextRoundBlocked = isApiError(record.error) && record.error.code === 'NEXT_ROUND_PLAYED';
  const canOverride = isSuperAdmin || t.hostClan && me?.memberships.some((x) => x.clanSlug === t.hostClan.slug && x.roles.includes('OWNER'));

  const ratedPlayers = new Set(allGames.flatMap((g) => [g.homePlayerId, g.awayPlayerId]).filter(Boolean)).size;

  const update = (i: number, patch: Partial<GameInput>) => setGames((gs) => gs.map((g, j) => (j === i ? { ...g, ...patch } : g)));

  const save = () => {
    setTried(true);
    if (isWalkover) {
      walkover.mutate({ winner: woWinner, version: m.version, note: editReason.trim() || null }, { onSuccess: () => navigate(base) });
      return;
    }
    if (validation || needsNote || needsReason || unresolved) return;
    record.mutate(
      {
        version: m.version,
        games: allGames.map((g, i) => ({
          order: i + 1,
          homePlayerId: g.homePlayerId,
          awayPlayerId: g.awayPlayerId,
          homeGoals: g.homeGoals ?? 0,
          awayGoals: g.awayGoals ?? 0,
          decider: !!g.decider,
        })),
        tieBreakWinner: outcome.by === 'HOST_DECIDES' ? tieWinner : null,
        tieBreakNote: outcome.by === 'HOST_DECIDES' ? tieNote.trim() : null,
        editReason: isEdit ? editReason.trim() : null,
        override: override || undefined,
      },
      { onSuccess: () => navigate(base) },
    );
  };

  const outcomeText =
    outcome.winner === 'DRAW'
      ? 'Draw'
      : outcome.winner === 'UNRESOLVED'
        ? 'Level — tie break needed'
        : `${outcome.winner === 'HOME' ? home.displayName : away.displayName} win${outcome.by !== t.matchFormat.decideBy ? ` (${outcome.by.replace(/_/g, ' ').toLowerCase()})` : ''}`;

  const renderRow = (g: GameInput, i: number, isDecider = false) => {
    const set = (patch: Partial<GameInput>) => {
      if (isDecider) setDecider((d) => (d ? { ...d, ...patch } : d));
      else update(i, patch);
    };
    const takenHome = new Set(games.filter((_, j) => j !== i || isDecider).map((x) => x.homePlayerId));
    const takenAway = new Set(games.filter((_, j) => j !== i || isDecider).map((x) => x.awayPlayerId));
    return (
      <div key={isDecider ? "decider" : i} className="grid grid-cols-[2.25rem_1fr_3.25rem_auto_3.25rem_1fr] items-center gap-1.5 sm:gap-2">
        <span className="text-xs font-semibold text-site-muted">{isDecider ? 'Dec' : `G${i + 1}`}</span>
        {single ? (
          <span className="truncate text-sm">{homeOpts[0]?.displayName ?? home.displayName}</span>
        ) : (
          <select className="input px-1.5" value={g.homePlayerId} onChange={(e) => set({ homePlayerId: e.target.value })} aria-label={`Home player game ${i + 1}`}>
            <option value="">Player…</option>
            {homeOpts.filter((u) => isDecider || u.id === g.homePlayerId || !takenHome.has(u.id)).map((u) => (
              <option key={u.id} value={u.id}>
                {u.displayName}
              </option>
            ))}
          </select>
        )}
        <input
          className="input px-1 text-center"
          inputMode="numeric"
          aria-label="Home goals"
          value={g.homeGoals ?? ''}
          onChange={(e) => set({ homeGoals: scoreValue(e.target.value) })}
        />
        <span className="text-center">-</span>
        <input
          className="input px-1 text-center"
          inputMode="numeric"
          aria-label="Away goals"
          value={g.awayGoals ?? ''}
          onChange={(e) => set({ awayGoals: scoreValue(e.target.value) })}
        />
        {single ? (
          <span className="truncate text-right text-sm">{awayOpts[0]?.displayName ?? away.displayName}</span>
        ) : (
          <select className="input px-1.5" value={g.awayPlayerId} onChange={(e) => set({ awayPlayerId: e.target.value })} aria-label={`Away player game ${i + 1}`}>
            <option value="">Player…</option>
            {awayOpts.filter((u) => isDecider || u.id === g.awayPlayerId || !takenAway.has(u.id)).map((u) => (
              <option key={u.id} value={u.id}>
                {u.displayName}
              </option>
            ))}
          </select>
        )}
      </div>
    );
  };

  return (
    <div className="card mx-auto max-w-3xl">
      <h2 className="text-lg font-bold">
        {isEdit ? 'Edit result' : 'Record result'} · {m.roundLabel}
        {m.leg > 1 ? ` (leg ${m.leg})` : ''}
      </h2>
      {!single ? <p className="text-sm text-site-muted">Pick who played each game. Subs can replace starters.</p> : null}

      {disputed && m.dispute ? (
        <div className="mt-3 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-900">
          <b>Disputed by {m.dispute.by.displayName}:</b> “{m.dispute.reason}”
          <div className="mt-1 text-xs">Saving corrected scores settles the dispute; your reason is shown to both sides.</div>
        </div>
      ) : null}

      {isEdit && m.result ? (
        <div className="mt-3 rounded-lg bg-gray-50 p-3 text-sm">
          <div className="font-medium">
            Previous: {home.displayName} {m.result.homeScore} - {m.result.awayScore} {away.displayName}
          </div>
          <div className="text-site-muted">
            {m.games.map((g) => `${g.decider ? 'Dec' : `G${g.order}`} ${g.homePlayer?.displayName ?? '?'} ${g.homeGoals}-${g.awayGoals} ${g.awayPlayer?.displayName ?? '?'}`).join(' · ')}
          </div>
        </div>
      ) : null}

      <div className="mt-4 grid grid-cols-[2.25rem_1fr_auto_1fr] items-center gap-2 text-sm font-semibold">
        <span />
        <span className="flex items-center gap-2">
          <ClanCrest name={home.displayName} logoUrl={home.logoUrl} size={24} /> {home.displayName}
        </span>
        <span />
        <span className="flex items-center justify-end gap-2">
          {away.displayName} <ClanCrest name={away.displayName} logoUrl={away.logoUrl} size={24} />
        </span>
      </div>

      <fieldset disabled={isWalkover} className={`mt-2 space-y-2 ${isWalkover ? 'opacity-40' : ''}`}>
        {games.map((g, i) => (
          renderRow(g, i)
        ))}
        {decider ? renderRow(decider, games.length, true) : null}
      </fieldset>

      {!isWalkover ? (
        <div className="mt-4 rounded-lg bg-clan-50 px-3 py-2 text-sm">
          Aggregate ({t.matchFormat.decideBy === 'GAMES_WON' ? 'games won' : 'goals'}){' '}
          <b>
            {home.displayName} {agg.homeScore} - {agg.awayScore} {away.displayName}
          </b>{' '}
          {agg.complete ? <span className="ml-1">{outcomeText}</span> : null}
        </div>
      ) : null}

      {!isWalkover && showTieBreak ? (
        <div className="mt-3 space-y-2 rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm">
          <div className="font-semibold">Tie break</div>
          {allowDecider && !decider ? (
            <button className="btn" onClick={() => setDecider({ homePlayerId: '', awayPlayerId: '', homeGoals: null, awayGoals: null, decider: true })}>
              Add decider game
            </button>
          ) : null}
          {decider ? (
            <button className="btn" onClick={() => setDecider(null)}>
              Remove decider game
            </button>
          ) : null}
          {allowPick && !decider ? (
            <div className="space-y-2">
              <div className="flex flex-wrap gap-4">
                <span>Host picks the winner:</span>
                <label className="flex items-center gap-1.5">
                  <input type="radio" checked={tieWinner === 'HOME'} onChange={() => setTieWinner('HOME')} /> {home.displayName}
                </label>
                <label className="flex items-center gap-1.5">
                  <input type="radio" checked={tieWinner === 'AWAY'} onChange={() => setTieWinner('AWAY')} /> {away.displayName}
                </label>
              </div>
              <input className="input" placeholder="Required note, e.g. penalties won 4-3 in the decider" value={tieNote} onChange={(e) => setTieNote(e.target.value)} />
              {tried && needsNote ? <p className="field-error">Add a note explaining the decision.</p> : null}
            </div>
          ) : null}
          {t.matchFormat.legs === 2 ? <p className="hint">Two-legged tie: the server adds both legs before applying the tie break.</p> : null}
        </div>
      ) : null}

      <label className="mt-4 flex items-center gap-2 text-sm">
        <input type="checkbox" checked={isWalkover} onChange={(e) => setIsWalkover(e.target.checked)} /> Record as walkover
      </label>
      {isWalkover ? (
        <div className="mt-2 flex flex-wrap gap-4 text-sm">
          <span>Winner:</span>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={woWinner === 'HOME'} onChange={() => setWoWinner('HOME')} /> {home.displayName}
          </label>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={woWinner === 'AWAY'} onChange={() => setWoWinner('AWAY')} /> {away.displayName}
          </label>
          <span className="text-site-muted">
            Scored {t.walkoverScore.home}-{t.walkoverScore.away}; counts for points, not Elo.
          </span>
        </div>
      ) : null}

      {isEdit ? (
        <label className="mt-4 block">
          <span className="label">{disputed ? 'How the dispute was settled' : 'Reason for the edit'}</span>
          <input className="input" value={editReason} onChange={(e) => setEditReason(e.target.value)} placeholder="Score typo in game 2" />
          {tried && needsReason && !isWalkover ? <p className="field-error">A reason is required; it is stored in the audit log.</p> : null}
        </label>
      ) : null}

      {tried && validation && !isWalkover ? <p className="field-error mt-3 text-sm">{validation}</p> : null}
      {tried && unresolved && !isWalkover ? <p className="field-error mt-1 text-sm">The match is level: add a decider game or pick a winner.</p> : null}
      <ProblemMessage error={record.error || walkover.error} className="mt-3" />
      {nextRoundBlocked && canOverride ? (
        <label className="mt-2 flex items-center gap-2 text-sm text-red-800">
          <input type="checkbox" checked={override} onChange={(e) => setOverride(e.target.checked)} /> Override: edit anyway and recompute later rounds
        </label>
      ) : null}

      <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
        <p className="text-xs text-site-muted">
          {isSuperAdmin
            ? isWalkover
              ? 'Saving updates standings and notifies both sides.'
              : `Saving updates standings${t.rated ? ` and Elo for ${ratedPlayers} players` : ''} and notifies both sides.`
            : `Saving notifies both sides${knockout ? ' and moves the winner on in the bracket' : ''}. Standings${t.rated && !isWalkover ? ` and Elo for ${ratedPlayers} players` : ''} update once the super admin approves the result.`}
        </p>
        <div className="flex gap-2">
          <Link to={base} className="btn">
            Cancel
          </Link>
          <button className="btn-clan" disabled={record.isPending || walkover.isPending} onClick={save}>
            Save result
          </button>
        </div>
      </div>
    </div>
  );
}
