import type { ReactNode } from 'react';
import { displayUrl } from '../../app/brand';
import { fromLocalInput, toLocalInput } from '../../app/format';
import { slugify } from '../../app/reserved';
import type { CreateTournamentRequest, DecideBy, EntryPolicy, ParticipantType, Structure, TieBreak, Tournament, UserLite } from '../../api/types';
import { InvitePicker, type InviteChoice } from '../../components/InvitePicker';
import { UserPicker } from '../../components/UserPicker';

/** Form state shared by the create wizard and the edit page. */
export interface Draft {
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
  invites: InviteChoice[]; // players, clans or subteams from any clan (matches participantType)
  maxEntries: number;
  registrationClosesAt: string;
  roundIntervalDays: number;
  rated: boolean;
  coHosts: UserLite[];
}

/** Field name -> reason it can't be changed right now. A present key disables that field. */
export type Locks = Partial<Record<'slug' | 'participantType' | 'rated', string>>;

export type SetDraft = <K extends keyof Draft>(k: K, v: Draft[K]) => void;

export function emptyDraft(canSetRated: boolean): Draft {
  return {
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
    invites: [],
    maxEntries: 8,
    registrationClosesAt: '',
    roundIntervalDays: 7,
    rated: canSetRated,
    coHosts: [],
  };
}

export function draftFromTournament(t: Tournament): Draft {
  return {
    name: t.name,
    slug: t.slug,
    slugTouched: true,
    description: t.description ?? '',
    startsAt: toLocalInput(t.startsAt),
    participantType: t.participantType,
    structure: t.structure,
    legs: t.matchFormat.legs,
    doubleRoundRobin: t.doubleRoundRobin,
    groupCount: t.groups?.count ?? 2,
    advancePerGroup: t.groups?.advancePerGroup ?? 2,
    starters: t.matchFormat.starters,
    subs: t.matchFormat.subs,
    decideBy: t.matchFormat.decideBy,
    tieBreak: t.matchFormat.tieBreak,
    win: t.points.win,
    draw: t.points.draw,
    loss: t.points.loss,
    entryPolicy: t.entryPolicy,
    invites: t.invited.map((i) => ({ refId: i.refId, name: i.name })),
    maxEntries: t.maxEntries,
    registrationClosesAt: toLocalInput(t.registrationClosesAt),
    roundIntervalDays: t.roundIntervalDays,
    rated: t.rated,
    // the creator is always a host and isn't sent as a co-host
    coHosts: t.hosts.slice(1),
  };
}

export function toRequest(d: Draft, canSetRated: boolean): CreateTournamentRequest {
  const single = d.participantType === 'PLAYER';
  return {
    name: d.name.trim(),
    slug: d.slug || undefined,
    description: d.description.trim() || null,
    participantType: d.participantType,
    structure: d.structure,
    entryPolicy: d.entryPolicy,
    invited: d.entryPolicy !== 'INVITE_ONLY' ? [] : d.invites.map((i) => ({ type: d.participantType, refId: i.refId })),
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
}

/** Per-section validation; returns the first problem or null. */
export function sectionError(section: 'basics' | 'format' | 'entry', d: Draft, minEntries = 2): string | null {
  if (section === 'basics' && d.name.trim().length < 3) return 'Enter a name (3+ characters).';
  if (section === 'format' && d.structure === 'GROUPS_THEN_KNOCKOUT' && d.groupCount * d.advancePerGroup < 2) return 'At least 2 entries must advance from the groups.';
  if (section === 'entry' && d.maxEntries < minEntries) return minEntries > 2 ? `Max entries can't be below the ${minEntries} entries already in.` : 'Allow at least 2 entries.';
  if (section === 'entry' && d.entryPolicy === 'INVITE_ONLY' && d.invites.length === 0) return 'Invite at least one entry.';
  return null;
}

export function Radio<T extends string | number>({ name, value, current, onChange, disabled, children }: { name: string; value: T; current: T; onChange: (v: T) => void; disabled?: boolean; children: ReactNode }) {
  return (
    <label className={`flex items-center gap-1.5 text-sm ${disabled ? 'text-site-muted' : ''}`}>
      <input type="radio" name={name} checked={current === value} disabled={disabled} onChange={() => onChange(value)} /> {children}
    </label>
  );
}

function LockNote({ reason }: { reason?: string }) {
  return reason ? <p className="hint">{reason}</p> : null;
}

export function BasicsFields({ d, setD, clanSlug, locks = {} }: { d: Draft; setD: (f: (p: Draft) => Draft) => void; clanSlug: string; locks?: Locks }) {
  const set: SetDraft = (k, v) => setD((p) => ({ ...p, [k]: v }));
  return (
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
          <span className="text-site-muted">{displayUrl(`/${clanSlug}/tournaments/`)}</span>
          <input className="input" value={d.slug} disabled={!!locks.slug} onChange={(e) => setD((p) => ({ ...p, slug: slugify(e.target.value), slugTouched: true }))} />
        </div>
        <LockNote reason={locks.slug} />
      </label>
      <label className="block">
        <span className="label">Description</span>
        <textarea className="input h-20" value={d.description} maxLength={2000} onChange={(e) => set('description', e.target.value)} />
      </label>
      <label className="block">
        <span className="label">Starts</span>
        <input type="datetime-local" className="input max-w-xs" value={d.startsAt} onChange={(e) => set('startsAt', e.target.value)} />
      </label>
    </div>
  );
}

export function FormatFields({ d, setD, locks = {} }: { d: Draft; setD: (f: (p: Draft) => Draft) => void; locks?: Locks }) {
  const set: SetDraft = (k, v) => setD((p) => ({ ...p, [k]: v }));
  const single = d.participantType === 'PLAYER';
  const hasKnockout = d.structure !== 'LEAGUE';
  // switching participant type invalidates invites of the old type
  const setType = (v: ParticipantType) => setD((p) => ({ ...p, participantType: v, invites: v === p.participantType ? p.invites : [] }));
  return (
    <div className="space-y-4">
      <fieldset>
        <legend className="label">Participants</legend>
        <div className="flex flex-wrap gap-4">
          <Radio name="pt" value="PLAYER" current={d.participantType} disabled={!!locks.participantType} onChange={setType}>Single player</Radio>
          <Radio name="pt" value="CLAN" current={d.participantType} disabled={!!locks.participantType} onChange={setType}>Clan vs clan</Radio>
          <Radio name="pt" value="SUBTEAM" current={d.participantType} disabled={!!locks.participantType} onChange={setType}>Subteam vs subteam</Radio>
        </div>
        <LockNote reason={locks.participantType} />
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
            Groups <input type="number" min={2} max={16} className="input w-20" value={d.groupCount} onChange={(e) => set('groupCount', Number(e.target.value))} />
          </label>
          <label className="flex items-center gap-2">
            Advance per group <input type="number" min={1} max={4} className="input w-20" value={d.advancePerGroup} onChange={(e) => set('advancePerGroup', Number(e.target.value))} />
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
  );
}

export function EntryFields({
  d,
  setD,
  clan,
  canSetRated,
  locks = {},
}: {
  d: Draft;
  setD: (f: (p: Draft) => Draft) => void;
  clan: { id: string; name: string };
  canSetRated: boolean;
  locks?: Locks;
}) {
  const set: SetDraft = (k, v) => setD((p) => ({ ...p, [k]: v }));
  const ratedLock = locks.rated ?? (canSetRated ? undefined : 'Only the clan owner can make a tournament rated.');
  const noun = { PLAYER: 'players', CLAN: 'clans', SUBTEAM: 'subteams' }[d.participantType];
  return (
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
        <div>
          <span className="label">Invite {noun}</span>
          <p className="hint mb-1">Search any clan, not just {clan.name}.</p>
          <InvitePicker participantType={d.participantType} value={d.invites} onChange={(v) => set('invites', v)} hostClanId={clan.id} />
        </div>
      ) : null}
      <div className="flex flex-wrap gap-4 text-sm">
        <label className="flex items-center gap-2">
          Max entries <input type="number" min={2} max={128} className="input w-24" value={d.maxEntries} onChange={(e) => set('maxEntries', Number(e.target.value))} />
        </label>
        <label className="flex items-center gap-2">
          Registration closes <input type="datetime-local" className="input w-auto" value={d.registrationClosesAt} onChange={(e) => set('registrationClosesAt', e.target.value)} />
        </label>
        <label className="flex items-center gap-2">
          Days per round <input type="number" min={1} max={60} className="input w-20" value={d.roundIntervalDays} onChange={(e) => set('roundIntervalDays', Number(e.target.value))} />
        </label>
      </div>
      <label className={`flex items-center gap-2 text-sm ${ratedLock ? 'text-site-muted' : ''}`}>
        <input type="checkbox" disabled={!!ratedLock} checked={d.rated} onChange={(e) => set('rated', e.target.checked)} />
        Rated (counts toward Elo) {ratedLock ? <span className="text-xs">— {ratedLock}</span> : null}
      </label>
      <div>
        <span className="label">Co-hosts</span>
        <UserPicker value={d.coHosts} onChange={(v) => set('coHosts', v)} placeholder="Search clan members…" />
      </div>
    </div>
  );
}
