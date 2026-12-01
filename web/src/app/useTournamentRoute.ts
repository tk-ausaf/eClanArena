import { useParams } from 'react-router-dom';
import { useTournamentBySlug } from '../api/hooks';
import { useClanContext } from '../layouts/ClanLayout';

/** Resolves /:clan/tournaments/:t to the tournament (id-based endpoints are used after this). */
export function useTournamentRoute() {
  const clan = useClanContext();
  const { t = '', matchId } = useParams();
  const tq = useTournamentBySlug(clan.slug, t);
  return { clan, tslug: t, matchId, tq, base: `/${clan.slug}/tournaments/${t}` };
}
