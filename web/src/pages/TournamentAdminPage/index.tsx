import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { formatDateTime } from '../../app/format';
import { useTournamentRoute } from '../../app/useTournamentRoute';
import {
  useCancelTournament, useDecideEntry, useLockTournament, usePublishTournament, useSetSeeds, useTournamentAdmin, useUnlockRoster, useWalkoverAny,
} from '../../api/hooks';
import type { LockResult, Match, Side } from '../../api/types';
import { StatusPill } from '../../components/badges';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Confirm, EmptyState, Modal, Spinner } from '../../components/ui';

export function TournamentAdminPage() {
  const { clan, tq, base } = useTournamentRoute();
  const admin = useTournamentAdmin(tq.data?.id);
  const id = tq.data?.id ?? '';
  const decide = useDecideEntry(id);
  const setSeeds = useSetSeeds(id);
  const lock = useLockTournament(id);
  const publish = usePublishTournament();
  const cancel = useCancelTournament();
  const unlock = useUnlockRoster(id);
  const walkover = useWalkoverAny();
  const [seeds, setSeedState] = useState<Record<string, string>>({});
  const [preview, setPreview] = useState<LockResult | null>(null);
  const [confirmCancel, setConfirmCancel] = useState(false);
  const [wo, setWo] = useState<{ match: Match; winner: Side } | null>(null);

  useEffect(() => {
    if (admin.data) {
      const s: Record<string, string> = {};
      for (const e of admin.data.entries) s[e.id] = e.seed ? String(e.seed) : '';
      setSeedState(s);
    }
  }, [admin.data]);

  if (tq.isPending || (tq.data && admin.isPending)) return <Spinner />;
  if (tq.isError) return <ProblemMessage error={tq.error} />;
  if (!tq.data.canManage) return <ProblemMessage error={new Error('Only this tournament’s hosts can open its admin page.')} />;
  if (admin.isError) return <ProblemMessage error={admin.error} />;
  if (!admin.data) return <Spinner />;
  const { tournament: t, entries, warnings, overdue } = admin.data;
  const accepted = entries.filter((e) => e.status === 'ACCEPTED');
  const preLock = t.status === 'DRAFT' || t.status === 'REGISTRATION';
  const live = t.status === 'LOCKED' || t.status === 'ONGOING';
  const error = decide.error || setSeeds.error || lock.error || publish.error || cancel.error || unlock.error || walkover.error;

  const saveSeeds = () => {
    const list = accepted
      .map((e) => ({ entryId: e.id, seed: Number(seeds[e.id]) }))
      .filter((x) => Number.isInteger(x.seed) && x.seed > 0);
    setSeeds.mutate(list);
  };

  return (
    <div className="space-y-4">
      <section className="card">
        <div className="flex flex-wrap items-center gap-3">
          <h2 className="flex-1 text-lg font-bold">
            <Link to={base} className="hover:underline">
              {t.name}
            </Link>{' '}
            admin
          </h2>
          <span className="text-sm">
            Status: <StatusPill status={t.status} />
          </span>
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          {preLock ? (
            <Link className="btn" to={`${base}/edit`}>
              Edit settings
            </Link>
          ) : null}
          {t.status === 'DRAFT' ? (
            <button className="btn-clan" disabled={publish.isPending} onClick={() => publish.mutate({ id: t.id, version: t.version })}>
              Publish (open registration)
            </button>
          ) : null}
          {t.status === 'REGISTRATION' ? (
            <button
              className="btn-clan"
              disabled={warnings.length > 0 || accepted.length < 2 || lock.isPending}
              title={warnings.length ? 'Clear roster warnings first' : accepted.length < 2 ? 'Accept at least 2 entries' : undefined}
              onClick={() => lock.mutate({ version: t.version, dryRun: true }, { onSuccess: setPreview })}
            >
              Lock and generate
            </button>
          ) : null}
          {t.status !== 'COMPLETED' && t.status !== 'CANCELLED' ? (
            <button className="btn" onClick={() => setConfirmCancel(true)}>
              Cancel tournament
            </button>
          ) : null}
        </div>
        <ProblemMessage error={error} className="mt-3" />
      </section>

      <section className="card">
        <div className="mb-2 flex items-center justify-between">
          <h3 className="section-title mb-0">
            Entries ({accepted.length} of {t.maxEntries})
          </h3>
          {preLock ? (
            <button className="btn" disabled={setSeeds.isPending} onClick={saveSeeds}>
              Save seeds
            </button>
          ) : null}
        </div>
        {entries.length === 0 ? (
          <EmptyState>No entries yet.</EmptyState>
        ) : (
          <div className="overflow-x-auto">
            <table className="table min-w-[560px]">
              <thead>
                <tr>
                  <th className="w-20">Seed</th>
                  <th>Entry</th>
                  {t.participantType !== 'PLAYER' ? <th className="text-center">Roster</th> : null}
                  <th>Status</th>
                  <th className="text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {entries.map((e) => (
                  <tr key={e.id}>
                    <td>
                      {e.status === 'ACCEPTED' && preLock ? (
                        <input
                          type="number"
                          min={1}
                          className="input w-16 py-1"
                          value={seeds[e.id] ?? ''}
                          onChange={(ev) => setSeedState((s) => ({ ...s, [e.id]: ev.target.value }))}
                          aria-label={`Seed for ${e.displayName}`}
                        />
                      ) : (
                        e.seed ?? '-'
                      )}
                    </td>
                    <td className="font-medium">{e.displayName}</td>
                    {t.participantType !== 'PLAYER' ? (
                      <td className="text-center">
                        {e.roster.length}
                        {e.rosterLocked ? ' 🔒' : ''}
                      </td>
                    ) : null}
                    <td>
                      <StatusPill status={e.status} />
                    </td>
                    <td className="text-right">
                      <span className="inline-flex gap-2">
                        {e.status === 'PENDING' ? (
                          <>
                            <button className="btn-clan" disabled={decide.isPending} onClick={() => decide.mutate({ entryId: e.id, decision: 'ACCEPT' })}>
                              Accept
                            </button>
                            <button className="btn" disabled={decide.isPending} onClick={() => decide.mutate({ entryId: e.id, decision: 'REJECT' })}>
                              Reject
                            </button>
                          </>
                        ) : null}
                        {live && e.rosterLocked && t.participantType !== 'PLAYER' ? (
                          <button className="btn" disabled={unlock.isPending} onClick={() => unlock.mutate(e.id)}>
                            Unlock roster
                          </button>
                        ) : null}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {warnings.length > 0 ? (
        <section className="card border-amber-300 bg-amber-50">
          <h3 className="section-title">Roster warnings</h3>
          <ul className="space-y-1 text-sm text-amber-900">
            {warnings.map((w) => (
              <li key={w.userId}>! {w.message}</li>
            ))}
          </ul>
        </section>
      ) : null}

      {live ? (
        <section className="card">
          <h3 className="section-title">Overdue matches</h3>
          {overdue.length === 0 ? (
            <p className="text-sm text-site-muted">Nothing overdue.</p>
          ) : (
            <ul className="divide-y divide-site-border text-sm">
              {overdue.map((m) => (
                <li key={m.id} className="flex flex-wrap items-center gap-2 py-2">
                  <span className="flex-1">
                    {m.roundLabel}: <b>{m.home?.displayName}</b> vs <b>{m.away?.displayName}</b>
                    <span className="text-site-muted"> · deadline {formatDateTime(m.deadline, clan.timezone)}</span>
                  </span>
                  <Link className="btn" to={`${base}/matches/${m.id}/result`}>
                    Record result
                  </Link>
                  <button className="btn" onClick={() => setWo({ match: m, winner: 'HOME' })}>
                    Walkover to {m.home?.displayName}
                  </button>
                  <button className="btn" onClick={() => setWo({ match: m, winner: 'AWAY' })}>
                    Walkover to {m.away?.displayName}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>
      ) : null}

      <Modal open={!!preview} onClose={() => setPreview(null)} title="Fixture preview">
        {preview ? (
          <>
            <p className="text-sm">
              {preview.rounds} rounds, {preview.matchesCreated} matches. Round 1:
            </p>
            <ul className="mt-2 max-h-64 space-y-1 overflow-y-auto text-sm">
              {preview.firstRound.map((f, i) => (
                <li key={i} className="flex justify-between gap-2 rounded bg-gray-50 px-2 py-1">
                  <span>
                    {f.home} vs {f.away}
                  </span>
                  <span className="text-site-muted">{f.deadline ? formatDateTime(f.deadline, clan.timezone) : ''}</span>
                </li>
              ))}
            </ul>
            <p className="mt-3 text-xs text-site-muted">Locking closes registration and locks rosters. Hosts can still unlock a single roster later.</p>
            <ProblemMessage error={lock.error} className="mt-2" />
            <div className="mt-4 flex justify-end gap-2">
              <button className="btn" onClick={() => setPreview(null)}>
                Back
              </button>
              <button
                className="btn-clan"
                disabled={lock.isPending}
                onClick={() => lock.mutate({ version: t.version, dryRun: false }, { onSuccess: () => setPreview(null) })}
              >
                Confirm and generate
              </button>
            </div>
          </>
        ) : null}
      </Modal>

      <Confirm
        open={confirmCancel}
        title={`Cancel ${t.name}?`}
        message="Results already entered stay in history, and rated Elo changes are kept. This can't be undone."
        danger
        confirmLabel="Cancel tournament"
        busy={cancel.isPending}
        onClose={() => setConfirmCancel(false)}
        onConfirm={() => cancel.mutate({ id: t.id, version: t.version }, { onSettled: () => setConfirmCancel(false) })}
      />
      <Confirm
        open={!!wo}
        title="Record walkover?"
        message={
          wo
            ? `${wo.winner === 'HOME' ? wo.match.home?.displayName : wo.match.away?.displayName} wins ${t.walkoverScore.home}-${t.walkoverScore.away}. Walkovers count for points but not Elo.`
            : ''
        }
        confirmLabel="Record walkover"
        busy={walkover.isPending}
        onClose={() => setWo(null)}
        onConfirm={() => wo && walkover.mutate({ matchId: wo.match.id, winner: wo.winner, version: wo.match.version }, { onSettled: () => setWo(null) })}
      />
    </div>
  );
}
