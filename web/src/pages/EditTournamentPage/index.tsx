import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import { useTournamentRoute } from '../../app/useTournamentRoute';
import { useUpdateTournament } from '../../api/hooks';
import { ApiError } from '../../api/client';
import type { Tournament } from '../../api/types';
import { ProblemMessage } from '../../components/ProblemMessage';
import { StatusPill } from '../../components/badges';
import { Spinner } from '../../components/ui';
import { BasicsFields, EntryFields, FormatFields, draftFromTournament, sectionError, toRequest, type Draft, type Locks } from '../CreateTournamentPage/form';
import { TournamentSummaryAside } from '../CreateTournamentPage';

/** Hosts edit a tournament's settings while it is a draft or open for registration (PATCH /tournaments/{id}). */
export function EditTournamentPage() {
  const { clan, tq, base } = useTournamentRoute();
  if (tq.isPending) return <Spinner />;
  if (tq.isError) return <ProblemMessage error={tq.error} />;
  const t = tq.data;
  if (!t.canManage) return <ProblemMessage error={new Error('Only this tournament’s hosts can edit its settings.')} />;
  if (t.status !== 'DRAFT' && t.status !== 'REGISTRATION') {
    return (
      <div className="card space-y-2 text-sm">
        <h2 className="text-lg font-bold">{t.name}</h2>
        <p>
          Status: <StatusPill status={t.status} />
        </p>
        <p>Settings are locked once fixtures are generated. Hosts can still manage entries, rosters and results from the admin page.</p>
        <Link className="btn" to={`${base}/admin`}>
          Back to admin
        </Link>
      </div>
    );
  }
  // remount the form when the server copy changes (after a save or a conflict reload)
  return <EditForm key={`${t.id}:${t.version}`} t={t} clan={clan} base={base} />;
}

function EditForm({ t, clan, base }: { t: Tournament; clan: { id: string; name: string; slug: string }; base: string }) {
  const navigate = useNavigate();
  const qc = useQueryClient();
  const update = useUpdateTournament();
  const [d, setD] = useState<Draft>(() => draftFromTournament(t));
  const [conflict, setConflict] = useState(false);
  const initial = useMemo(() => JSON.stringify(draftFromTournament(t)), [t]);
  const dirty = JSON.stringify(d) !== initial;

  const locks: Locks = {
    slug: 'The address can’t change after creation, so shared links keep working.',
    ...(t.status !== 'DRAFT' ? { participantType: 'Participant type can only change while the tournament is a draft.' } : {}),
    ...(!t.canSetRated ? { rated: 'Only the clan owner can change whether a tournament is rated.' } : {}),
  };

  const err = sectionError('basics', d) ?? sectionError('format', d) ?? sectionError('entry', d, Math.max(2, t.entriesCount));

  useEffect(() => {
    if (!dirty) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [dirty]);

  const save = () => {
    const body = toRequest(d, t.canSetRated);
    delete body.slug; // the address is fixed after creation
    update.mutate(
      { id: t.id, body: { ...body, rated: d.rated, version: t.version } },
      {
        onSuccess: () => navigate(base),
        onError: (e) => {
          if (e instanceof ApiError && e.code === 'VERSION_CONFLICT') setConflict(true);
        },
      },
    );
  };

  const reload = async () => {
    setConflict(false);
    update.reset();
    await qc.invalidateQueries({ queryKey: ['tournament'] });
  };

  return (
    <div className="grid gap-5 lg:grid-cols-[1fr_260px]">
      <div className="space-y-4">
        <div className="card flex flex-wrap items-center gap-3">
          <h2 className="flex-1 text-lg font-bold">
            Edit{' '}
            <Link to={base} className="hover:underline">
              {t.name}
            </Link>
          </h2>
          <span className="text-sm">
            Status: <StatusPill status={t.status} />
          </span>
        </div>
        {t.status === 'REGISTRATION' ? (
          <p className="card text-sm">
            Registration is open with {t.entriesCount} {t.entriesCount === 1 ? 'entry' : 'entries'}. Changes apply to everyone already entered; newly
            invited teams or players are notified when you save.
          </p>
        ) : null}
        <section className="card">
          <h3 className="section-title">Basics</h3>
          <BasicsFields d={d} setD={setD} clanSlug={clan.slug} locks={locks} />
        </section>
        <section className="card">
          <h3 className="section-title">Format</h3>
          <FormatFields d={d} setD={setD} locks={locks} />
        </section>
        <section className="card">
          <h3 className="section-title">Entry</h3>
          <EntryFields d={d} setD={setD} clan={clan} canSetRated={t.canSetRated} locks={locks} />
        </section>

        <div className="card space-y-3">
          {conflict ? (
            <div className="rounded-lg border border-site-border bg-gray-50 p-3 text-sm">
              Someone else changed this tournament while you were editing. Reload to see their changes, then make yours again.
              <div className="mt-2">
                <button className="btn-clan" onClick={() => reload().catch(() => undefined)}>
                  Reload latest
                </button>
              </div>
            </div>
          ) : (
            <ProblemMessage error={update.error} />
          )}
          {err ? <p className="field-error">{err}</p> : null}
          <div className="flex flex-wrap justify-end gap-2">
            <Link className="btn" to={base}>
              Cancel
            </Link>
            <button className="btn-clan" disabled={!!err || !dirty || update.isPending || conflict} onClick={save}>
              {update.isPending ? 'Saving…' : 'Save changes'}
            </button>
          </div>
        </div>
      </div>
      <TournamentSummaryAside d={d} clanName={clan.name} single={d.participantType === 'PLAYER'} />
    </div>
  );
}
