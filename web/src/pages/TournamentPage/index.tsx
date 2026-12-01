import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../app/auth';
import { absoluteUrl } from '../../app/brand';
import { formatDateTime } from '../../app/format';
import { useTournamentRoute } from '../../app/useTournamentRoute';
import { isApiError } from '../../api/client';
import { useBracket, useMatch, useOverview } from '../../api/hooks';
import type { ExportText, RoundBlock, Tournament, TournamentOverview } from '../../api/types';
import { Bracket } from '../../components/Bracket';
import { FixtureTextPanel } from '../../components/FixtureTextPanel';
import { MatchCard } from '../../components/MatchCard';
import { NotFoundBlock, ProblemMessage } from '../../components/ProblemMessage';
import { StandingsTable } from '../../components/StandingsTable';
import { StatusPill } from '../../components/badges';
import { formatLabel } from '../../components/TournamentRow';
import { EmptyState, Modal, Spinner, Tabs } from '../../components/ui';
import { EnterDialog } from './EnterDialog';
import { EntriesTab } from './EntriesTab';

type Tab = 'standings' | 'fixtures' | 'bracket' | 'entries' | 'rules';

function describe(t: Tournament): string {
  const parts = [formatLabel(t)];
  if (t.participantType !== 'PLAYER') parts.push(t.matchFormat.decideBy === 'GAMES_WON' ? 'games won' : 'goal aggregate');
  if (t.matchFormat.legs === 2) parts.push('two legs');
  parts.push(t.rated ? 'rated' : 'unrated');
  return parts.join(', ');
}

function RoundSection({ block, ov, clanSlug, tslug, tz }: { block: RoundBlock; ov: TournamentOverview; clanSlug: string; tslug: string; tz: string }) {
  const [panel, setPanel] = useState<ExportText['type'] | null>(null);
  const t = ov.tournament;
  const allDone = block.matches.every((m) => m.result || m.status === 'BYE' || m.status === 'VOID');
  return (
    <section className="mt-5">
      <div className="mb-2 flex items-center justify-between">
        <h3 className="section-title mb-0">{block.label}</h3>
        {t.canManage ? (
          <button className="btn" onClick={() => setPanel(allDone ? 'results' : 'fixtures')}>
            {allDone ? 'Copy results' : 'Copy fixtures'}
          </button>
        ) : null}
      </div>
      <div className="grid gap-2 md:grid-cols-2">
        {block.matches.map((m) => (
          <MatchCard key={m.id} match={m} clanSlug={clanSlug} tournamentSlug={tslug} tz={tz} />
        ))}
      </div>
      {panel ? <FixtureTextPanel tournamentId={t.id} type={panel} round={block.round} open onClose={() => setPanel(null)} /> : null}
    </section>
  );
}

function MatchModal({ matchId, clanSlug, tslug, onClose }: { matchId: string; clanSlug: string; tslug: string; onClose: () => void }) {
  const m = useMatch(matchId);
  return (
    <Modal open onClose={onClose} title={m.data?.roundLabel ?? 'Match'}>
      {m.isPending ? <Spinner /> : m.isError ? <ProblemMessage error={m.error} /> : <MatchCard match={m.data} clanSlug={clanSlug} tournamentSlug={tslug} />}
    </Modal>
  );
}

function Rules({ t }: { t: Tournament }) {
  const f = t.matchFormat;
  const rows: [string, string][] = [
    ['Participants', { PLAYER: 'Single player', CLAN: 'Clan vs clan', SUBTEAM: 'Subteam vs subteam' }[t.participantType]],
    ['Structure', { KNOCKOUT: 'Knockout', LEAGUE: 'League', GROUPS_THEN_KNOCKOUT: 'Groups then knockout' }[t.structure]],
    ['Entry', { OPEN: 'Open (host approves)', CLAN_ONLY: `${t.hostClan.name} only`, INVITE_ONLY: 'Invite only' }[t.entryPolicy]],
    ['Max entries', String(t.maxEntries)],
  ];
  if (t.participantType !== 'PLAYER') {
    rows.push(['Lineup', `${f.starters} starters + ${f.subs} subs, ${f.games} games per match`]);
    rows.push(['Decided by', f.decideBy === 'GAMES_WON' ? 'Games won (a drawn game counts for neither side)' : 'Goal aggregate']);
  }
  if (t.structure !== 'LEAGUE') {
    rows.push(['Knockout legs', String(f.legs)]);
    rows.push(['Tie break', { GOAL_AGGREGATE: 'Goal aggregate', DECIDER_GAME: 'Decider game', HOST_DECIDES: 'Host decides (with a note)' }[f.tieBreak]]);
  }
  if (t.structure !== 'KNOCKOUT') rows.push(['Points', `Win ${t.points.win}, draw ${t.points.draw}, loss ${t.points.loss}`]);
  if (t.groups) rows.push(['Groups', `${t.groups.count} groups, top ${t.groups.advancePerGroup} advance`]);
  rows.push(['Walkover', `${t.walkoverScore.home}-${t.walkoverScore.away}, counts for points not Elo`]);
  rows.push(['Rated', t.rated ? 'Yes, games count toward Elo' : 'No']);
  rows.push(['Round length', `${t.roundIntervalDays} days`]);
  rows.push(['Hosts', t.hosts.map((h) => h.displayName).join(', ') || '-']);
  return (
    <div className="space-y-3">
      {t.description ? <p className="whitespace-pre-line text-sm">{t.description}</p> : null}
      <dl className="grid gap-x-4 gap-y-2 text-sm sm:grid-cols-[160px_1fr]">
        {rows.map(([k, v]) => (
          <div key={k} className="contents">
            <dt className="font-medium text-site-muted">{k}</dt>
            <dd>{v}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

export function TournamentPage() {
  const { clan, tslug, tq, base } = useTournamentRoute();
  const { me } = useAuth();
  const [params, setParams] = useSearchParams();
  const ov = useOverview(tq.data?.id);
  const isKO = tq.data ? tq.data.structure !== 'LEAGUE' : false;
  const bracket = useBracket(tq.data?.id, isKO);
  const [tab, setTab] = useState<Tab>('standings');
  const [enterOpen, setEnterOpen] = useState(false);
  const [shareMsg, setShareMsg] = useState<string | null>(null);
  const [openMatch, setOpenMatch] = useState<string | null>(null);
  const [standingsPanel, setStandingsPanel] = useState(false);

  useEffect(() => {
    if (params.get('enter') === '1' && me) {
      setEnterOpen(true);
      params.delete('enter');
      setParams(params, { replace: true });
    }
  }, [params, setParams, me]);

  useEffect(() => {
    if (tq.data?.structure === 'KNOCKOUT') setTab((cur) => (cur === 'standings' ? 'bracket' : cur));
  }, [tq.data?.structure]);

  if (tq.isPending) return <Spinner />;
  if (tq.isError) return isApiError(tq.error) && tq.error.status === 404 ? <NotFoundBlock what="tournament" /> : <ProblemMessage error={tq.error} />;
  const t = tq.data;
  if (ov.isPending) return <Spinner />;
  if (ov.isError) return <ProblemMessage error={ov.error} />;
  const o = ov.data;
  const tz = clan.timezone;

  const share = async () => {
    const url = absoluteUrl(base);
    const nav = navigator as Navigator & { share?: (d: { title: string; url: string }) => Promise<void> };
    try {
      if (nav.share) await nav.share({ title: t.name, url });
      else {
        await navigator.clipboard.writeText(url);
        setShareMsg('Link copied');
      }
    } catch {
      /* user cancelled */
    }
  };

  const tabs: { value: Tab; label: string }[] = [];
  if (t.structure !== 'KNOCKOUT') tabs.push({ value: 'standings', label: 'Standings' });
  tabs.push({ value: 'fixtures', label: 'Fixtures' });
  if (isKO) tabs.push({ value: 'bracket', label: 'Bracket' });
  tabs.push({ value: 'entries', label: `Entries ${o.entries.length}` });
  tabs.push({ value: 'rules', label: 'Rules' });

  const mm = o.myMatch;
  // league/group results recorded but not yet approved by the super admin aren't in the tables
  const awaiting = o.rounds
    .flatMap((b) => b.matches)
    .filter((m) => (m.stage === 'LEAGUE' || m.stage === 'GROUP') && m.result && m.status !== 'VOID' && m.status !== 'BYE' && m.approval !== 'APPROVED').length;
  const canEnter = !!me && t.status === 'REGISTRATION' && (t.canEnter ?? true) && !t.myEntry;

  return (
    <div>
      <section className="card">
        <div className="flex flex-wrap items-start gap-3">
          <span className="text-2xl" aria-hidden>
            🏆
          </span>
          <div className="min-w-0 flex-1">
            <h2 className="text-xl font-bold">{t.name}</h2>
            <p className="text-sm text-site-muted">
              Hosted by {t.hostClan.name}. {describe(t)}.
            </p>
            {t.winner ? (
              <p className="mt-1 text-sm font-semibold">
                Winner: {t.winner.displayName}
                {t.runnerUp ? <span className="font-normal text-site-muted"> · Runner-up: {t.runnerUp.displayName}</span> : null}
              </p>
            ) : null}
            {t.status === 'REGISTRATION' && t.registrationClosesAt ? (
              <p className="mt-1 text-sm">
                {t.entriesCount} of {t.maxEntries} entered · Registration closes {formatDateTime(t.registrationClosesAt, tz)}
              </p>
            ) : null}
          </div>
          <StatusPill status={t.status} />
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          {canEnter ? (
            <button className="btn-clan" onClick={() => setEnterOpen(true)}>
              Enter
            </button>
          ) : null}
          {!me && t.status === 'REGISTRATION' ? (
            <Link className="btn-clan" to={`/login?next=${encodeURIComponent(base)}`}>
              Log in to enter
            </Link>
          ) : null}
          {t.myEntry ? <span className="btn cursor-default">Entered as {t.myEntry.displayName} ({t.myEntry.status.toLowerCase()})</span> : null}
          {t.canManage ? (
            <Link className="btn" to={`${base}/admin`}>
              Admin
            </Link>
          ) : null}
          {t.canManage && (t.status === 'DRAFT' || t.status === 'REGISTRATION') ? (
            <Link className="btn" to={`${base}/edit`}>
              Edit
            </Link>
          ) : null}
          <button className="btn" onClick={share}>
            Share
          </button>
          {shareMsg ? <span className="self-center text-xs text-site-muted">{shareMsg}</span> : null}
        </div>
      </section>

      {mm ? (
        <section className="card mt-4 border-l-4 border-l-clan-primary">
          <div className="text-xs font-semibold uppercase tracking-wide text-clan-700">Your match</div>
          <div className="mt-1 flex flex-wrap items-center gap-2 text-sm">
            <b>{mm.match.roundLabel}</b>
            <span>
              {mm.match.home?.displayName ?? 'TBD'} vs {mm.match.away?.displayName ?? 'TBD'}
            </span>
            {mm.match.scheduledAt ? <span className="ml-auto font-semibold">Kick-off {formatDateTime(mm.match.scheduledAt, tz)}</span> : null}
            {mm.match.deadline ? <span className={`${mm.match.scheduledAt ? '' : 'ml-auto '}text-site-muted`}>Deadline {formatDateTime(mm.match.deadline, tz)}</span> : null}
          </div>
          <div className="mt-1 flex flex-wrap items-center justify-between gap-2 text-sm">
            <span>
              {mm.myGameOrder && mm.opponentPlayer
                ? `You play game ${mm.myGameOrder} vs ${mm.opponentPlayer.displayName}`
                : mm.opponentPlayer
                  ? `You play ${mm.opponentPlayer.displayName}`
                  : 'Waiting for lineups'}
            </span>
            {mm.match.permissions.canLineupHome || mm.match.permissions.canLineupAway ? (
              <Link className="btn" to={`${base}/matches/${mm.match.id}/lineup`}>
                {mm.mySide === 'HOME' ? (mm.match.lineups.homeSubmitted ? 'View lineup' : 'Submit lineup') : mm.match.lineups.awaySubmitted ? 'View lineup' : 'Submit lineup'}
              </Link>
            ) : null}
          </div>
        </section>
      ) : null}

      <div className="mt-4">
        <Tabs clan items={tabs} value={tabs.some((x) => x.value === tab) ? tab : tabs[0].value} onChange={setTab} />
      </div>

      <div className="mt-4">
        {tab === 'standings' && t.structure !== 'KNOCKOUT' ? (
          o.standings.length === 0 ? (
            <EmptyState>Standings appear once fixtures are generated.</EmptyState>
          ) : (
            <div className="card space-y-5">
              {awaiting > 0 ? (
                <p className="rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-900">
                  {awaiting} {awaiting === 1 ? 'result is' : 'results are'} awaiting approval and not counted in the table yet.
                </p>
              ) : null}
              {t.canManage ? (
                <div className="flex justify-end">
                  <button className="btn" onClick={() => setStandingsPanel(true)}>
                    Copy standings
                  </button>
                </div>
              ) : null}
              {o.standings.map((s) => (
                <StandingsTable key={s.groupId ?? 'all'} table={s} highlightEntryId={t.myEntry?.id} gamesColumn={t.participantType !== 'PLAYER'} />
              ))}
            </div>
          )
        ) : null}

        {tab === 'fixtures' ? (
          o.rounds.length === 0 ? (
            <EmptyState>Fixtures are generated when the host locks the tournament.</EmptyState>
          ) : (
            o.rounds.map((b) => <RoundSection key={`${b.stage}-${b.groupId ?? ''}-${b.round}`} block={b} ov={o} clanSlug={clan.slug} tslug={tslug} tz={tz} />)
          )
        ) : null}

        {tab === 'bracket' && isKO ? (
          <div className="card">
            {bracket.isPending ? <Spinner /> : bracket.isError ? <ProblemMessage error={bracket.error} /> : <Bracket data={bracket.data} onOpenMatch={setOpenMatch} />}
          </div>
        ) : null}

        {tab === 'entries' ? <EntriesTab tournament={t} entries={o.entries} /> : null}
        {tab === 'rules' ? (
          <div className="card">
            <Rules t={t} />
          </div>
        ) : null}
      </div>

      <EnterDialog tournament={t} open={enterOpen} onClose={() => setEnterOpen(false)} />
      {openMatch ? <MatchModal matchId={openMatch} clanSlug={clan.slug} tslug={tslug} onClose={() => setOpenMatch(null)} /> : null}
      {standingsPanel ? <FixtureTextPanel tournamentId={t.id} type="standings" open onClose={() => setStandingsPanel(false)} /> : null}
    </div>
  );
}
