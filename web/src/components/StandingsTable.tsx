import type { StandingsTable as Table } from '../api/types';
import { EmptyState } from './ui';

const FORM_STYLE = { W: 'bg-emerald-500', D: 'bg-gray-400', L: 'bg-red-500' } as const;

export function StandingsTable({ table, highlightEntryId, gamesColumn = true }: { table: Table; highlightEntryId?: string | null; gamesColumn?: boolean }) {
  if (table.rows.length === 0) return <EmptyState>No standings yet.</EmptyState>;
  return (
    <div className="overflow-x-auto">
      {table.groupId ? <h3 className="section-title">Group {table.groupId}</h3> : null}
      <table className="table min-w-[520px]">
        <thead>
          <tr>
            <th className="w-8">#</th>
            <th>Entry</th>
            <th className="text-center">P</th>
            <th className="text-center">W</th>
            <th className="text-center">D</th>
            <th className="text-center">L</th>
            {gamesColumn ? <th className="text-center">GW-GL</th> : null}
            <th className="text-center">GD</th>
            <th className="text-center">Pts</th>
            <th>Form</th>
          </tr>
        </thead>
        <tbody>
          {table.rows.map((r) => {
            const gd = r.goalsFor - r.goalsAgainst;
            return (
              <tr key={r.entryId} className={r.entryId === highlightEntryId ? 'bg-clan-50' : undefined}>
                <td className="font-semibold">{r.rank}</td>
                <td className="font-medium">{r.displayName}</td>
                <td className="text-center">{r.played}</td>
                <td className="text-center">{r.won}</td>
                <td className="text-center">{r.drawn}</td>
                <td className="text-center">{r.lost}</td>
                {gamesColumn ? (
                  <td className="text-center">
                    {r.gamesFor}-{r.gamesAgainst}
                  </td>
                ) : null}
                <td className="text-center">{gd > 0 ? `+${gd}` : gd}</td>
                <td className="text-center font-bold">{r.points}</td>
                <td>
                  <span className="flex gap-0.5">
                    {r.form.slice(-5).map((f, i) => (
                      <span key={i} title={f} className={`inline-flex h-4 w-4 items-center justify-center rounded-sm text-[10px] font-bold text-white ${FORM_STYLE[f]}`}>
                        {f}
                      </span>
                    ))}
                  </span>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
