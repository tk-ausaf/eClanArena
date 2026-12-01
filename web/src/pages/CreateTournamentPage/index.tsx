import { useMemo, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { displayUrl } from '../../app/brand';
import { fromLocalInput } from '../../app/format';
import { slugify } from '../../app/reserved';
import { useClans, useCreateTournament, usePublishTournament, useSubteams } from '../../api/hooks';
import type { CreateTournamentRequest, DecideBy, EntryPolicy, ParticipantType, Structure, TieBreak, UserLite } from '../../api/types';
import { useClanContext } from '../../layouts/ClanLayout';
import { ProblemMessage } from '../../components/ProblemMessage';
import { formatLabel } from '../../components/TournamentRow';
import { UserPicker } from '../../components/UserPicker';

interface Draft {
  name: string;
  slug: string;
  slugTouched: boolean;
  description: string;
  startsAt: string;
  participantType: ParticipantType;
  structure: Structure;
  legs: 1 | 2;
  doubleRoundRobin: boolean;
  groupCount: number;
  advancePerGroup: number;
  starters: number;
  subs: number;
  decideBy: DecideBy;
  tieBreak: TieBreak;
  win: number;
  draw: number;
  loss: number;
  entryPolicy: EntryPolicy;
  invitedPlayers: UserLite[];
  invitedIds: string[]; // clans or subteams
  maxEntries: number;
  registrationClosesAt: string;
  roundIntervalDays: number;
  rated: boolean;
  coHosts: UserLite[];
}

const STEPS = ['Basics', 'Format', 'Entry', 'Review'] as const;

function Radio<T extends string | number>({ name, value, current, onChange, children }: { name: string; value: T; current: T; onChange: (v: T) => void; children: ReactNode }) {
  return (
    <label className="flex items-center gap-1.5 text-sm">
      <input type="radio" name={name} checked={current === value} onChange={() => onChange(value)} /> {children}
    </label>
  );
}

export function CreateTournamentPage() {
  const clan = useClanContext();
  const { isSuperAdmin } = useAuth();
  const navigate = useNavigate();
  const canSetRated = clan.myRoles.includes('OWNER') || isSuperAdmin;
  const create = useCreateTournament(clan.slug);
  const publish = usePublishTournament();
  const subteams = useSubteams(clan.slug);
  const clans = useClans({ sort: 'name', size: 100, page: 0 });
  const [step, setStep] = useState(0);
  const [d, setD] = useState<Draft>({
    name: '',
    slug: '',
    slugTouched: false,
    description: '',
    startsAt: '',
    participantType: 'CLAN',
    structure: 'LEAGUE',
    legs: 1,
    doubleRoundRobin: false,
    groupCount: 2,
    advancePerGroup: 2,
    starters: 3,
    subs: 2,
    decideBy: 'GAMES_WON',
    tieBreak: 'GOAL_AGGREGATE',
    win: 3,
    draw: 1,
    loss: 0,
    entryPolicy: 'OPEN',
    invitedPlayers: [],
    invitedIds: [],
    maxEntries: 8,
    registrationClosesAt: '',
    roundIntervalDays: 7,
    rated: canSetRated,
    coHosts: [],
  });
  const set = <K extends keyof Draft>(k: K, v: Draft[K]) => setD((prev) => ({ ...prev, [k]: v }));
  const single = d.participantType === 'PLAYER';
  const hasKnockout = d.structure !== 'LEAGUE';

  const request = useMemo<CreateTournamentRequest>(() => {
    const invited =
      d.entryPolicy !== 'INVITE_ONLY'
        ? []
        : single
          ? d.invitedPlayers.map((u) => ({ type: 'PLAYER' as const, refId: u.id }))
          : d.invitedIds.map((id) => ({ type: d.participantType, refId: id }));
    return {
      name: d.name.trim(),
      slug: d.slug || undefined,
      description: d.description.trim() || null,
      participantType: d.participantType,
      structure: d.structure,
      entryPolicy: d.entryPolicy,
      invited,
      maxEntries: d.maxEntries,
      matchFormat: {
        starters: single ? 1 : d.starters,
        subs: single ? 0 : d.subs,
        decideBy: single ? 'GOAL_AGGREGATE' : d.decideBy,
        tieBreak: d.tieBreak,
        legs: d.legs,
      },
      points: { win: d.win, draw: d.draw, loss: d.loss },
      groups: d.structure === 'GROUPS_THEN_KNOCKOUT' ? { count: d.groupCount, advancePerGroup: d.advancePerGroup } : null,
      doubleRoundRobin: d.structure === 'LEAGUE' ? d.doubleRoundRobin : false,
      rated: canSetRated ? d.rated : false,
      coHostIds: d.coHosts.map((u) => u.id),
      registrationClosesAt: fromLocalInput(d.registrationClosesAt),
      startsAt: fromLocalInput(d.startsAt),
      roundIntervalDays: d.roundIntervalDays,
    };
  }, [d, single, canSetRated]);

  const stepError = (s: number): string | null => {
    if (s === 0 && d.name.trim().length < 3) return 'Enter a name (3+ characters).';
    if (s === 1 && d.structure === 'GROUPS_THEN_KNOCKOUT' && d.groupCount * d.advancePerGroup < 2) return 'At least 2 entries must advance from the groups.';
    if (s === 2 && d.maxEntries < 2) return 'Allow at least 2 entries.';
    if (s === 2 && d.entryPolicy === 'INVITE_ONLY' && (single ? d.invitedPlayers.length : d.invitedIds.length) === 0) return 'Invite at least one entry.';
    return null;
  };
  const err = stepError(step);

  const submit = async (andPublish: boolean) => {
    const res = await create.mutateAsync(request);
    if (andPublish) await publish.mutateAsync({ id: res.id, version: res.version });
    const tslug = res.url.split('/').filter(Boolean).pop() ?? '';
    navigate(`/${clan.slug}/tournaments/${tslug}`);
  };

  const inviteOptions =
    d.participantType === 'CLAN'
      ? (clans.data?.items ?? []).map((c) => ({ id: c.id, name: c.name }))
      : (subteams.data ?? []).map((s) => ({ id: s.id, name: s.name }));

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

        {step === 0 ? (
          <div className="space-y-3">
            <label className="block">
              <span className="label">Name</span>
              <input
                className="input"
                value={d.name}
                maxLength={60}
                onChange={(e) => setD((p) => ({ ...p, name: e.target.value, slug: p.slugTouched ? p.slug : slugify(e.target.value) }))}
              />
            </label>
            <label className="block">
              <span className="label">URL</span>
              <div className="flex items-center gap-1 text-sm">
                <span className="text-site-muted">{displayUrl(`/${clan.slug}/tournaments/`)}</span>
                <input className="input" value={d.slug} onChange={(e) => setD((p) => ({ ...p, slug: slugify(e.target.value), slugTouched: true }))} />
              </div>
            </label>
            <label className="block">
              <span className="label">Description</span>
              <textarea className="input h-20" value={d.description} maxLength={1000} onChange={(e) => set('description', e.target.value)} />
            </label>
            <label className="block">
              <span className="label">Starts</span>
              <input type="datetime-local" className="input max-w-xs" value={d.startsAt} onChange={(e) => set('startsAt', e.target.value)} />
            </label>
          </div>
        ) : null}

        {step === 1 ? (
          <div className="space-y-4">
            <fieldset>
              <legend className="label">Participants</legend>
              <div className="flex flex-wrap gap-4">
                <Radio name="pt" value="PLAYER" current={d.participantType} onChange={(v) => { set('participantType', v); set('invitedIds', []); }}>Single player</Radio>
                <Radio name="pt" value="CLAN" current={d.participantType} onChange={(v) => { set('participantType', v); set('invitedIds', []); }}>Clan vs clan</Radio>
                <Radio name="pt" value="SUBTEAM" current={d.participantType} onChange={(v) => { set('participantType', v); set('invitedIds', []); }}>Subteam vs subteam</Radio>
              </div>
            </fieldset>
            <fieldset>
              <legend className="label">Structure</legend>
              <div className="flex flex-wrap gap-4">
                <Radio name="st" value="KNOCKOUT" current={d.structure} onChange={(v) => set('structure', v)}>Knockout</Radio>
                <Radio name="st" value="LEAGUE" current={d.structure} onChange={(v) => set('structure', v)}>League</Radio>
                <Radio name="st" value="GROUPS_THEN_KNOCKOUT" current={d.structure} onChange={(v) => set('structure', v)}>Groups + knockout</Radio>
              </div>
            </fieldset>
            {d.structure === 'LEAGUE' ? (
              <label className="flex items-center gap-2 text-sm">
                <input type="checkbox" checked={d.doubleRoundRobin} onChange={(e) => set('doubleRoundRobin', e.target.checked)} /> Double round robin (home and away)
              </label>
            ) : null}
            {d.structure === 'GROUPS_THEN_KNOCKOUT' ? (
              <div className="flex flex-wrap gap-4 text-sm">
                <label className="flex items-center gap-2">
                  Groups <input type="number" min={1} max={16} className="input w-20" value={d.groupCount} onChange={(e) => set('groupCount', Number(e.target.value))} />
                </label>
                <label className="flex items-center gap-2">
                  Advance per group <input type="number" min={1} max={8} className="input w-20" value={d.advancePerGroup} onChange={(e) => set('advancePerGroup', Number(e.target.value))} />
                </label>
              </div>
            ) : null}
            {hasKnockout ? (
              <fieldset>
                <legend className="label">Knockout legs</legend>
                <div className="flex gap-4">
                  <Radio<1 | 2> name="legs" value={1} current={d.legs} onChange={(v) => set('legs', v)}>1</Radio>
                  <Radio<1 | 2> name="legs" value={2} current={d.legs} onChange={(v) => set('legs', v)}>2</Radio>
                </div>
              </fieldset>
            ) : null}
            {!single ? (
              <>
                <div className="flex flex-wrap gap-4 text-sm">
                  <label className="flex items-center gap-2">
                    Starters
                    <select className="input w-20" value={d.starters} onChange={(e) => set('starters', Number(e.target.value))}>
                      {[1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}
                    </select>
                  </label>
                  <label className="flex items-center gap-2">
                    Subs
                    <select className="input w-20" value={d.subs} onChange={(e) => set('subs', Number(e.target.value))}>
                      {[0, 1, 2, 3].map((n) => <option key={n}>{n}</option>)}
                    </select>
                  </label>
                </div>
                <fieldset>
                  <legend className="label">Decided by</legend>
                  <div className="flex gap-4">
                    <Radio name="db" value="GAMES_WON" current={d.decideBy} onChange={(v) => set('decideBy', v)}>Games won</Radio>
                    <Radio name="db" value="GOAL_AGGREGATE" current={d.decideBy} onChange={(v) => set('decideBy', v)}>Goal aggregate</Radio>
                  </div>
                </fieldset>
              </>
            ) : null}
            {hasKnockout ? (
              <label className="flex items-center gap-2 text-sm">
                Knockout tie break
                <select className="input w-auto" value={d.tieBreak} onChange={(e) => set('tieBreak', e.target.value as TieBreak)}>
                  <option value="GOAL_AGGREGATE">Goal aggregate</option>
                  <option value="DECIDER_GAME">Decider game</option>
                  <option value="HOST_DECIDES">Host decides</option>
                </select>
              </label>
            ) : null}
            {d.structure !== 'KNOCKOUT' ? (
              <div className="flex flex-wrap items-center gap-3 text-sm">
                <span className="font-medium">Points</span>
                <label className="flex items-center gap-1">Win <input type="number" min={0} max={10} className="input w-16" value={d.win} onChange={(e) => set('win', Number(e.target.value))} /></label>
                <label className="flex items-center gap-1">Draw <input type="number" min={0} max={10} className="input w-16" value={d.draw} onChange={(e) => set('draw', Number(e.target.value))} /></label>
                <label className="flex items-center gap-1">Loss <input type="number" min={0} max={10} className="input w-16" value={d.loss} onChange={(e) => set('loss', Number(e.target.value))} /></label>
              </div>
            ) : null}
          </div>
        ) : null}

        {step === 2 ? (
          <div className="space-y-4">
            <fieldset>
              <legend className="label">Who can enter</legend>
              <div className="flex flex-wrap gap-4">
                <Radio name="ep" value="OPEN" current={d.entryPolicy} onChange={(v) => set('entryPolicy', v)}>Open</Radio>
                <Radio name="ep" value="CLAN_ONLY" current={d.entryPolicy} onChange={(v) => set('entryPolicy', v)}>{clan.name} only</Radio>
                <Radio name="ep" value="INVITE_ONLY" current={d.entryPolicy} onChange={(v) => set('entryPolicy', v)}>Invite only</Radio>
              </div>
              {d.entryPolicy === 'OPEN' ? <p className="hint">Open entries need host approval.</p> : null}
            </fieldset>
            {d.entryPolicy === 'INVITE_ONLY' ? (
              single ? (
                <div>
                  <span className="label">Invite players</span>
                  <UserPicker value={d.invitedPlayers} onChange={(v) => set('invitedPlayers', v)} />
                </div>
              ) : (
                <div>
                  <span className="label">Invite {d.participantType === 'CLAN' ? 'clans' : 'subteams'}</span>
                  <div className="grid max-h-48 grid-cols-2 gap-1 overflow-y-auto rounded-lg border border-site-border p-2 text-sm">
                    {inviteOptions.map((o) => (
                      <label key={o.id} className="flex items-center gap-1.5">
                        <input
                          type="checkbox"
                          checked={d.invitedIds.includes(o.id)}
                          onChange={(e) => set('invitedIds', e.target.checked ? [...d.invitedIds, o.id] : d.invitedIds.filter((x) => x !== o.id))}
                        />
                        {o.name}
                      </label>
                    ))}
                  </div>
                </div>
              )
            ) : null}
            <div className="flex flex-wrap gap-4 text-sm">
              <label className="flex items-center gap-2">
                Max entries <input type="number" min={2} max={256} className="input w-24" value={d.maxEntries} onChange={(e) => set('maxEntries', Number(e.target.value))} />
              </label>
              <label className="flex items-center gap-2">
                Registration closes <input type="datetime-local" className="input w-auto" value={d.registrationClosesAt} onChange={(e) => set('registrationClosesAt', e.target.value)} />
              </label>
              <label className="flex items-center gap-2">
                Days per round <input type="number" min={1} max={30} className="input w-20" value={d.roundIntervalDays} onChange={(e) => set('roundIntervalDays', Number(e.target.value))} />
              </label>
            </div>
            <label className={`flex items-center gap-2 text-sm ${canSetRated ? '' : 'text-site-muted'}`}>
              <input type="checkbox" disabled={!canSetRated} checked={canSetRated && d.rated} onChange={(e) => set('rated', e.target.checked)} />
              Rated (counts toward Elo) {canSetRated ? null : <span className="text-xs">— only the Owner can set this</span>}
            </label>
            <div>
              <span className="label">Co-hosts</span>
              <UserPicker value={d.coHosts} onChange={(v) => set('coHosts', v)} />
            </div>
          </div>
        ) : null}

        {step === 3 ? (
          <div className="space-y-2 text-sm">
            <p>
              <b>{request.name}</b> · {displayUrl(`/${clan.slug}/tournaments/${d.slug}`)}
            </p>
            <p>{formatLabel({ participantType: request.participantType, structure: request.structure, matchFormat: { ...request.matchFormat, games: request.matchFormat.starters } })}</p>
            <p className="text-site-muted">Publish opens registration. Save as draft keeps it private to hosts and admins.</p>
            <ProblemMessage error={create.error || publish.error} />
          </div>
        ) : null}

        {err && step < 3 ? <p className="field-error mt-3">{err}</p> : null}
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
            {{ OPEN: 'Open entry', CLAN_ONLY: `${clan.name} only`, INVITE_ONLY: 'Invite only' }[d.entryPolicy]}, max {d.maxEntries}
          </li>
          {d.structure !== 'KNOCKOUT' ? <li>Points {d.win}/{d.draw}/{d.loss}</li> : null}
          <li>{canSetRated && d.rated ? 'Rated' : 'Unrated'}</li>
          {d.coHosts.length ? <li>Co-hosts: {d.coHosts.map((u) => u.displayName).join(', ')}</li> : null}
        </ul>
      </aside>
    </div>
  );
}
