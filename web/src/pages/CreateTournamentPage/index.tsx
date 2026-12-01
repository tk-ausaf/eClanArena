import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { displayUrl } from '../../app/brand';
import { useCreateTournament, usePublishTournament } from '../../api/hooks';
import { useClanContext } from '../../layouts/ClanLayout';
import { ProblemMessage } from '../../components/ProblemMessage';
import { formatLabel } from '../../components/TournamentRow';
import { BasicsFields, EntryFields, FormatFields, emptyDraft, sectionError, toRequest, type Draft } from './form';

const STEPS = ['Basics', 'Format', 'Entry', 'Review'] as const;
const SECTIONS = ['basics', 'format', 'entry'] as const;

export function CreateTournamentPage() {
  const clan = useClanContext();
  const { isSuperAdmin } = useAuth();
  const navigate = useNavigate();
  const canSetRated = clan.myRoles.includes('OWNER') || isSuperAdmin;
  const create = useCreateTournament(clan.slug);
  const publish = usePublishTournament();
  const [step, setStep] = useState(0);
  const [d, setD] = useState<Draft>(() => emptyDraft(canSetRated));
  const single = d.participantType === 'PLAYER';

  const request = useMemo(() => toRequest(d, canSetRated), [d, canSetRated]);
  const err = step < 3 ? sectionError(SECTIONS[step], d) : null;

  const submit = async (andPublish: boolean) => {
    const res = await create.mutateAsync(request);
    if (andPublish) await publish.mutateAsync({ id: res.id, version: res.version });
    const tslug = res.url.split('/').filter(Boolean).pop() ?? '';
    navigate(`/${clan.slug}/tournaments/${tslug}`);
  };

  return (
    <div className="grid gap-5 lg:grid-cols-[1fr_260px]">
      <div className="card">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-lg font-bold">New tournament</h2>
          <ol className="flex gap-1 text-xs">
            {STEPS.map((s, i) => (
              <li key={s}>
                <button
                  className={`rounded-full px-2.5 py-1 font-medium ${i === step ? 'bg-clan-primary text-clan-on-primary' : i < step ? 'bg-clan-100' : 'bg-gray-100 text-site-muted'}`}
                  onClick={() => i < step && setStep(i)}
                >
                  {i + 1} {s}
                </button>
              </li>
            ))}
          </ol>
        </div>

        {step === 0 ? <BasicsFields d={d} setD={setD} clanSlug={clan.slug} /> : null}
        {step === 1 ? <FormatFields d={d} setD={setD} /> : null}
        {step === 2 ? <EntryFields d={d} setD={setD} clan={clan} canSetRated={canSetRated} /> : null}

        {step === 3 ? (
          <div className="space-y-2 text-sm">
            <p>
              <b>{request.name}</b> · {displayUrl(`/${clan.slug}/tournaments/${d.slug}`)}
            </p>
            <p>{formatLabel({ participantType: request.participantType, structure: request.structure, matchFormat: { ...request.matchFormat, games: request.matchFormat.starters } })}</p>
            {d.entryPolicy === 'INVITE_ONLY' ? <p>Invited: {d.invites.map((i) => i.name).join(', ')}</p> : null}
            <p className="text-site-muted">Publish opens registration and notifies invitees. Save as draft keeps it private to hosts and admins.</p>
            <ProblemMessage error={create.error || publish.error} />
          </div>
        ) : null}

        {err ? <p className="field-error mt-3">{err}</p> : null}
        <div className="mt-5 flex flex-wrap justify-between gap-2">
          <button className="btn" disabled={step === 0} onClick={() => setStep((s) => s - 1)}>
            Back
          </button>
          {step < 3 ? (
            <button className="btn-clan" disabled={!!err} onClick={() => setStep((s) => s + 1)}>
              Next
            </button>
          ) : (
            <div className="flex gap-2">
              <button className="btn" disabled={create.isPending || publish.isPending} onClick={() => submit(false).catch(() => undefined)}>
                Save as draft
              </button>
              <button className="btn-clan" disabled={create.isPending || publish.isPending} onClick={() => submit(true).catch(() => undefined)}>
                Publish
              </button>
            </div>
          )}
        </div>
      </div>

      <TournamentSummaryAside d={d} clanName={clan.name} single={single} />
    </div>
  );
}

export function TournamentSummaryAside({ d, clanName, single }: { d: Draft; clanName: string; single: boolean }) {
  return (
    <aside className="card h-fit text-sm lg:sticky lg:top-20">
      <h3 className="section-title">Summary</h3>
      <ul className="space-y-1 text-site-text">
        <li>{d.name || <span className="text-site-muted">Untitled</span>}</li>
        <li>{{ PLAYER: 'Single player', CLAN: 'Clan vs clan', SUBTEAM: 'Subteam vs subteam' }[d.participantType]}</li>
        <li>
          {{ KNOCKOUT: 'Knockout', LEAGUE: 'League', GROUPS_THEN_KNOCKOUT: `${d.groupCount} groups + knockout` }[d.structure]}
          {d.structure === 'LEAGUE' ? (d.doubleRoundRobin ? ', double round robin' : ', single round robin') : `, ${d.legs} leg${d.legs > 1 ? 's' : ''}`}
        </li>
        {!single ? <li>{d.starters}v{d.starters}{d.subs ? ` + ${d.subs} subs` : ''}</li> : null}
        {!single ? <li>{d.decideBy === 'GAMES_WON' ? 'Games won' : 'Goal aggregate'}</li> : null}
        <li>
          {{ OPEN: 'Open entry', CLAN_ONLY: `${clanName} only`, INVITE_ONLY: `Invite only (${d.invites.length})` }[d.entryPolicy]}, max {d.maxEntries}
        </li>
        {d.structure !== 'KNOCKOUT' ? <li>Points {d.win}/{d.draw}/{d.loss}</li> : null}
        <li>{d.rated ? 'Rated' : 'Unrated'}</li>
        {d.coHosts.length ? <li>Co-hosts: {d.coHosts.map((u) => u.displayName).join(', ')}</li> : null}
      </ul>
    </aside>
  );
}
