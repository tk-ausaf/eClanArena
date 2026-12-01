import type { DecideBy, Side, TieBreak } from '../../api/types';

export interface GameInput {
  homePlayerId: string;
  awayPlayerId: string;
  homeGoals: number | null;
  awayGoals: number | null;
  decider?: boolean;
}

export interface Aggregate {
  /** team score under the tournament's decideBy rule (games won, or goals) */
  homeScore: number;
  awayScore: number;
  homeGoals: number;
  awayGoals: number;
  /** every main game has both scores */
  complete: boolean;
}

const MAX_GOALS = 30;

export function isScore(v: number | null): v is number {
  return v !== null && Number.isInteger(v) && v >= 0 && v <= MAX_GOALS;
}

/** Aggregates the main games (decider excluded). A drawn game counts for neither side under GAMES_WON. */
export function computeAggregate(games: GameInput[], decideBy: DecideBy): Aggregate {
  let homeWins = 0;
  let awayWins = 0;
  let homeGoals = 0;
  let awayGoals = 0;
  let complete = true;
  for (const g of games) {
    if (g.decider) continue;
    if (!isScore(g.homeGoals) || !isScore(g.awayGoals)) {
      complete = false;
      continue;
    }
    homeGoals += g.homeGoals;
    awayGoals += g.awayGoals;
    if (g.homeGoals > g.awayGoals) homeWins++;
    else if (g.awayGoals > g.homeGoals) awayWins++;
  }
  return decideBy === 'GAMES_WON'
    ? { homeScore: homeWins, awayScore: awayWins, homeGoals, awayGoals, complete }
    : { homeScore: homeGoals, awayScore: awayGoals, homeGoals, awayGoals, complete };
}

export type Outcome = { winner: Side | 'DRAW' | 'UNRESOLVED'; by: string };

/**
 * Who wins this match. League: level means draw. Knockout: apply the tie break,
 * then a filled decider game, then the host's pick.
 */
export function resolveOutcome(
  agg: Aggregate,
  opts: { decideBy: DecideBy; knockout: boolean; tieBreak: TieBreak; decider?: GameInput | null; tieBreakWinner?: Side | null },
): Outcome {
  if (agg.homeScore !== agg.awayScore) return { winner: agg.homeScore > agg.awayScore ? 'HOME' : 'AWAY', by: opts.decideBy };
  if (!opts.knockout) return { winner: 'DRAW', by: opts.decideBy };
  if (opts.tieBreak === 'GOAL_AGGREGATE' && agg.homeGoals !== agg.awayGoals) {
    return { winner: agg.homeGoals > agg.awayGoals ? 'HOME' : 'AWAY', by: 'GOAL_AGGREGATE' };
  }
  const d = opts.decider;
  if (d && isScore(d.homeGoals) && isScore(d.awayGoals) && d.homeGoals !== d.awayGoals) {
    return { winner: d.homeGoals > d.awayGoals ? 'HOME' : 'AWAY', by: 'DECIDER_GAME' };
  }
  if (opts.tieBreakWinner) return { winner: opts.tieBreakWinner, by: 'HOST_DECIDES' };
  return { winner: 'UNRESOLVED', by: opts.tieBreak };
}

/** Returns the first problem with the entered games, worded for the UI, or null. */
export function validateGames(games: GameInput[]): string | null {
  for (const g of games) {
    if (!isScore(g.homeGoals) || !isScore(g.awayGoals)) return 'Enter a score for every game';
  }
  for (const g of games) {
    if (!g.homePlayerId || !g.awayPlayerId) return 'Pick who played each game';
  }
  const main = games.filter((g) => !g.decider);
  const home = main.map((g) => g.homePlayerId);
  const away = main.map((g) => g.awayPlayerId);
  if (new Set(home).size !== home.length || new Set(away).size !== away.length) return 'Each player can play only one game per match';
  return null;
}
