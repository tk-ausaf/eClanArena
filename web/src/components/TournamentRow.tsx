import { Link } from 'react-router-dom';
import type { TournamentSummary } from '../api/types';
import { formatShortDate } from '../app/format';
import { StatusPill } from './badges';

const PT: Record<string, string> = { PLAYER: 'Single player', CLAN: 'Clan vs clan', SUBTEAM: 'Subteam vs subteam' };
const ST: Record<string, string> = { KNOCKOUT: 'knockout', LEAGUE: 'league', GROUPS_THEN_KNOCKOUT: 'groups + knockout' };

export function formatLabel(t: Pick<TournamentSummary, 'participantType' | 'structure' | 'matchFormat'>): string {
  const base = `${PT[t.participantType]}, ${ST[t.structure]}`;
  if (t.participantType === 'PLAYER') return base;
  return `${base}, ${t.matchFormat.starters}v${t.matchFormat.starters}${t.matchFormat.subs ? `+${t.matchFormat.subs}` : ''}`;
}

export function TournamentRow({ t, showHost = false }: { t: TournamentSummary; showHost?: boolean }) {
  const url = `/${t.hostClan.slug}/tournaments/${t.slug}`;
  let detail = '';
  if (t.status === 'ONGOING' && t.currentRound && t.totalRounds) detail = `Round ${t.currentRound} of ${t.totalRounds}`;
  else if (t.status === 'REGISTRATION')
    detail = `${t.entriesCount} of ${t.maxEntries} entered${t.registrationClosesAt ? ` · Closes ${formatShortDate(t.registrationClosesAt)}` : ''}`;
  else detail = `${t.entriesCount} entries`;
  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 border-b border-site-border py-3 last:border-0">
      <span className="text-xl" aria-hidden>
        🏆
      </span>
      <div className="min-w-0 flex-1">
        <Link to={url} className="font-semibold hover:underline">
          {t.name}
        </Link>
        <div className="text-xs text-site-muted">
          {showHost ? `${t.hostClan.name} · ` : ''}
          {formatLabel(t)} · {detail}
          {t.rated ? ' · Rated' : ''}
        </div>
      </div>
      {t.canEnter && t.status === 'REGISTRATION' ? (
        <Link to={`${url}?enter=1`} className="btn">
          Enter
        </Link>
      ) : null}
      <StatusPill status={t.status} />
    </div>
  );
}
