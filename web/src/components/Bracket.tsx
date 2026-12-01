import type { Bracket as BracketData } from '../api/types';
import { EmptyState } from './ui';

type Side = BracketData['rounds'][number]['ties'][number]['home'];

function Slot({ side, winner }: { side: Side; winner: boolean }) {
  return (
    <div className={`flex items-center justify-between gap-2 px-2 py-1.5 text-sm ${winner ? 'font-bold' : ''}`}>
      <span className="truncate">{side ? (side.bye ? `${side.displayName} (bye)` : side.displayName) : <span className="text-site-muted">TBD</span>}</span>
      <span className="tabular-nums">{side?.score ?? ''}</span>
    </div>
  );
}

/**
 * Knockout bracket. Rounds are columns; on phones each column is nearly full width and
 * snaps, so the bracket scrolls sideways one round at a time.
 */
export function Bracket({ data, onOpenMatch }: { data: BracketData; onOpenMatch?: (matchId: string) => void }) {
  if (data.rounds.length === 0) return <EmptyState>The bracket is generated when the knockout stage starts.</EmptyState>;
  return (
    <div className="-mx-4 snap-x snap-mandatory overflow-x-auto px-4 pb-2 sm:mx-0 sm:px-0">
      <div className="flex gap-4">
        {data.rounds.map((round) => (
          <div key={round.round} className="flex w-[82vw] shrink-0 snap-start flex-col sm:w-56">
            <div className="mb-2 text-xs font-semibold uppercase tracking-wide text-site-muted">{round.label}</div>
            <div className="flex flex-1 flex-col justify-around gap-3">
              {round.ties.map((tie) => {
                const clickable = !!onOpenMatch && tie.matchIds.length > 0;
                return (
                  <button
                    key={tie.slot}
                    type="button"
                    disabled={!clickable}
                    onClick={() => clickable && onOpenMatch?.(tie.matchIds[0])}
                    className="divide-y divide-site-border rounded-lg border border-site-border bg-white text-left shadow-sm enabled:hover:border-clan-primary"
                  >
                    <Slot side={tie.home} winner={!!tie.winnerEntryId && tie.winnerEntryId === tie.home?.entryId} />
                    <Slot side={tie.away} winner={!!tie.winnerEntryId && tie.winnerEntryId === tie.away?.entryId} />
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
