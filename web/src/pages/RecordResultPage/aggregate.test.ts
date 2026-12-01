import { describe, expect, it } from 'vitest';
import { computeAggregate, resolveOutcome, validateGames, type GameInput } from './aggregate';

const g = (h: number | null, a: number | null, hp = 'h', ap = 'a', decider = false): GameInput => ({
  homePlayerId: hp,
  awayPlayerId: ap,
  homeGoals: h,
  awayGoals: a,
  decider,
});

describe('computeAggregate', () => {
  it('counts games won, ignoring drawn games', () => {
    const agg = computeAggregate([g(2, 1, 'h1', 'a1'), g(0, 2, 'h2', 'a2'), g(3, 3, 'h3', 'a3')], 'GAMES_WON');
    expect(agg).toMatchObject({ homeScore: 1, awayScore: 1, homeGoals: 5, awayGoals: 6, complete: true });
  });

  it('sums goals under goal aggregate', () => {
    const agg = computeAggregate([g(2, 1), g(0, 2), g(3, 1)], 'GOAL_AGGREGATE');
    expect(agg.homeScore).toBe(5);
    expect(agg.awayScore).toBe(4);
  });

  it('flags incomplete scores and ignores the decider', () => {
    expect(computeAggregate([g(1, null)], 'GAMES_WON').complete).toBe(false);
    expect(computeAggregate([g(1, 0), g(5, 0, 'x', 'y', true)], 'GAMES_WON').homeGoals).toBe(1);
  });
});

describe('resolveOutcome', () => {
  const base = { decideBy: 'GAMES_WON' as const, tieBreak: 'GOAL_AGGREGATE' as const };
  it('level league match is a draw', () => {
    const agg = computeAggregate([g(1, 0), g(0, 1)], 'GAMES_WON');
    expect(resolveOutcome(agg, { ...base, knockout: false }).winner).toBe('DRAW');
  });
  it('knockout falls back to goal aggregate', () => {
    const agg = computeAggregate([g(3, 0), g(0, 1)], 'GAMES_WON');
    expect(resolveOutcome(agg, { ...base, knockout: true })).toEqual({ winner: 'HOME', by: 'GOAL_AGGREGATE' });
  });
  it('uses decider, then host pick, else unresolved', () => {
    const agg = computeAggregate([g(1, 0), g(0, 1)], 'GAMES_WON');
    const opts = { ...base, knockout: true, tieBreak: 'DECIDER_GAME' as const };
    expect(resolveOutcome(agg, { ...opts, decider: g(0, 2, 'h', 'a', true) }).winner).toBe('AWAY');
    expect(resolveOutcome(agg, { ...opts, tieBreakWinner: 'HOME' }).by).toBe('HOST_DECIDES');
    expect(resolveOutcome(agg, opts).winner).toBe('UNRESOLVED');
  });
});

describe('validateGames', () => {
  it('requires every score', () => {
    expect(validateGames([g(1, null)])).toBe('Enter a score for every game');
    expect(validateGames([g(31, 0)])).toBe('Enter a score for every game');
  });
  it('rejects a player in two games', () => {
    expect(validateGames([g(1, 0, 'p1', 'q1'), g(2, 0, 'p1', 'q2')])).toBe('Each player can play only one game per match');
    expect(validateGames([g(1, 0, 'p1', 'q1'), g(2, 0, 'p2', 'q2')])).toBeNull();
  });
});
