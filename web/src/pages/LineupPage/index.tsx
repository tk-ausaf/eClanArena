import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { formatDateTime } from '../../app/format';
import { useTournamentRoute } from '../../app/useTournamentRoute';
import { useMatch, useSubmitLineup } from '../../api/hooks';
import type { Side, UserLite } from '../../api/types';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Spinner } from '../../components/ui';

function PlayerSelect({ value, options, taken, onChange, label }: { value: string; options: UserLite[]; taken: Set<string>; onChange: (id: string) => void; label: string }) {
  return (
    <select className="input" value={value} onChange={(e) => onChange(e.target.value)} aria-label={label}>
      <option value="">Choose player…</option>
      {options
        .filter((o) => o.id === value || !taken.has(o.id))
        .map((o) => (
          <option key={o.id} value={o.id}>
            {o.displayName}
          </option>
        ))}
    </select>
  );
}

/** T5 */
export function LineupPage() {
  const { clan, tq, base, matchId } = useTournamentRoute();
  const navigate = useNavigate();
  const mq = useMatch(matchId);
  const submit = useSubmitLineup(matchId ?? '');
  const [side, setSide] = useState<Side | null>(null);
  const [starters, setStarters] = useState<string[]>([]);
  const [subs, setSubs] = useState<string[]>([]);

  const t = tq.data;
  const m = mq.data;
  const nStarters = t?.matchFormat.starters ?? 1;
  const nSubs = t?.matchFormat.subs ?? 0;

  useEffect(() => {
    if (!m || side) return;
    const s: Side | null = m.permissions.canLineupHome ? 'HOME' : m.permissions.canLineupAway ? 'AWAY' : null;
    setSide(s);
  }, [m, side]);

  useEffect(() => {
    if (!m || !side) return;
    const existing = side === 'HOME' ? m.lineups.home : m.lineups.away;
    const pad = (arr: string[], n: number) => Array.from({ length: n }, (_, i) => arr[i] ?? '');
    setStarters(pad(existing?.starters.map((u) => u.id) ?? [], nStarters));
    setSubs(pad(existing?.subs.map((u) => u.id) ?? [], nSubs));
  }, [m, side, nStarters, nSubs]);

  if (tq.isPending || mq.isPending) return <Spinner />;
  if (tq.isError) return <ProblemMessage error={tq.error} />;
  if (mq.isError) return <ProblemMessage error={mq.error} />;
  if (!t || !m) return <Spinner />;
  if (!side) return <ProblemMessage error={new Error('Only captains or admins of a side in this match can submit its lineup.')} />;

  const mine = side === 'HOME' ? m.home : m.away;
  const opp = side === 'HOME' ? m.away : m.home;
  const oppSubmitted = side === 'HOME' ? m.lineups.awaySubmitted : m.lineups.homeSubmitted;
  const oppLineup = side === 'HOME' ? m.lineups.away : m.lineups.home;
  const roster = (side === 'HOME' ? m.rosters?.home : m.rosters?.away) ?? [];
  const taken = new Set([...starters, ...subs].filter(Boolean));
  const deadlinePassed = !!m.deadline && new Date(m.deadline).getTime() < Date.now();
  const mySubmitted = side === 'HOME' ? m.lineups.homeSubmitted : m.lineups.awaySubmitted;
  const locked = (mySubmitted && oppSubmitted) || deadlinePassed || !!m.result;
  const complete = starters.every(Boolean);
  const canBoth = m.permissions.canLineupHome && m.permissions.canLineupAway;

  return (
    <div className="card mx-auto max-w-2xl">
      <h2 className="text-lg font-bold">
        Lineup · {m.roundLabel} · {m.home?.displayName} vs {m.away?.displayName}
      </h2>
      {m.deadline ? <p className="text-sm text-site-muted">Deadline {formatDateTime(m.deadline, clan.timezone)}</p> : null}
      {canBoth ? (
        <div className="mt-2 flex gap-4 text-sm">
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={side === 'HOME'} onChange={() => setSide('HOME')} /> {m.home?.displayName}
          </label>
          <label className="flex items-center gap-1.5">
            <input type="radio" checked={side === 'AWAY'} onChange={() => setSide('AWAY')} /> {m.away?.displayName}
          </label>
        </div>
      ) : null}

      <h3 className="section-title mt-4">
        {mine?.displayName} starters ({nStarters})
      </h3>
      <div className="space-y-2">
        {starters.map((id, i) => (
          <div key={i} className="flex items-center gap-2">
            <span className="w-8 text-sm text-site-muted">G{i + 1}</span>
            <PlayerSelect
              label={`Game ${i + 1} starter`}
              value={id}
              options={roster}
              taken={taken}
              onChange={(v) => setStarters((s) => s.map((x, j) => (j === i ? v : x)))}
            />
          </div>
        ))}
      </div>
      {nSubs > 0 ? (
        <>
          <h3 className="section-title mt-4">Subs ({nSubs})</h3>
          <div className="grid gap-2 sm:grid-cols-2">
            {subs.map((id, i) => (
              <PlayerSelect key={i} label={`Sub ${i + 1}`} value={id} options={roster} taken={taken} onChange={(v) => setSubs((s) => s.map((x, j) => (j === i ? v : x)))} />
            ))}
          </div>
        </>
      ) : null}

      <p className="mt-4 text-sm text-site-muted">
        {opp?.displayName} lineup:{' '}
        {oppLineup ? oppLineup.starters.map((u, i) => `G${i + 1} ${u.displayName}`).join(', ') : oppSubmitted ? 'submitted, hidden until both sides submit' : 'not submitted yet'}
      </p>
      {locked ? <p className="mt-2 text-sm text-amber-800">Lineups are locked for this match.</p> : null}
      <ProblemMessage error={submit.error} className="mt-3" />
      <div className="mt-4 flex justify-end gap-2">
        <Link className="btn" to={base}>
          Back
        </Link>
        <button
          className="btn-clan"
          disabled={locked || !complete || submit.isPending}
          onClick={() =>
            submit.mutate({ side, starters, subs: subs.filter(Boolean) }, { onSuccess: () => navigate(base) })
          }
        >
          Submit lineup
        </button>
      </div>
    </div>
  );
}
