import { useState } from 'react';
import { formatDateTime } from '../../app/format';
import { useAdminClans, useAudit } from '../../api/hooks';
import type { AuditEntry } from '../../api/types';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { EmptyState, Modal, Spinner } from '../../components/ui';

const ACTIONS = [
  'CLAN_REGISTERED', 'CLAN_UPDATED', 'CLAN_STATUS_CHANGED', 'OWNER_TRANSFERRED', 'ROLE_GRANTED', 'ROLE_REVOKED',
  'MEMBER_REMOVED', 'RESULT_RECORDED', 'RESULT_EDITED', 'RESULT_APPROVED', 'RESULT_DISPUTED', 'WALKOVER_RECORDED',
  'TOURNAMENT_CANCELLED', 'ROSTER_UNLOCKED', 'DISPUTE_SETTLED', 'MATCH_VOIDED', 'ENTRY_RETIRED', 'RATINGS_RECOMPUTED',
];

function pretty(v: unknown): string {
  if (v === null || v === undefined) return '—';
  return JSON.stringify(v, null, 2);
}

/** Side-by-side before/after; differing top-level keys are highlighted. */
function DiffView({ entry }: { entry: AuditEntry }) {
  const before = (entry.before ?? {}) as Record<string, unknown>;
  const after = (entry.after ?? {}) as Record<string, unknown>;
  const isObj = typeof entry.before === 'object' && typeof entry.after === 'object';
  if (!isObj) {
    return (
      <div className="grid gap-2 sm:grid-cols-2">
        <pre className="overflow-x-auto rounded bg-red-50 p-2 text-xs">{pretty(entry.before)}</pre>
        <pre className="overflow-x-auto rounded bg-emerald-50 p-2 text-xs">{pretty(entry.after)}</pre>
      </div>
    );
  }
  const keys = Array.from(new Set([...Object.keys(before), ...Object.keys(after)]));
  return (
    <div className="overflow-x-auto">
      <table className="table text-xs">
        <thead>
          <tr>
            <th>Field</th>
            <th>Before</th>
            <th>After</th>
          </tr>
        </thead>
        <tbody>
          {keys.map((k) => {
            const b = pretty(before[k]);
            const a = pretty(after[k]);
            const changed = b !== a;
            return (
              <tr key={k} className={changed ? 'bg-amber-50' : undefined}>
                <td className="font-mono font-semibold">{k}</td>
                <td>
                  <pre className="whitespace-pre-wrap">{b}</pre>
                </td>
                <td>
                  <pre className="whitespace-pre-wrap">{a}</pre>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

/** A3 */
export function AdminAuditPage() {
  const [action, setAction] = useState('');
  const [clanId, setClanId] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [page, setPage] = useState(0);
  const [diff, setDiff] = useState<AuditEntry | null>(null);
  const clans = useAdminClans('', 0);
  const log = useAudit({
    action: action || undefined,
    clanId: clanId || undefined,
    from: from ? new Date(`${from}T00:00:00`).toISOString() : undefined,
    to: to ? new Date(`${to}T23:59:59`).toISOString() : undefined,
    page,
  });
  const reset = () => setPage(0);

  return (
    <div>
      <h1 className="page-title">Audit log</h1>
      <div className="mt-3 flex flex-wrap gap-3 text-sm">
        <select className="input w-auto" value={action} onChange={(e) => { setAction(e.target.value); reset(); }} aria-label="Action">
          <option value="">All actions</option>
          {ACTIONS.map((a) => (
            <option key={a}>{a}</option>
          ))}
        </select>
        <select className="input w-auto" value={clanId} onChange={(e) => { setClanId(e.target.value); reset(); }} aria-label="Clan">
          <option value="">All clans</option>
          {(clans.data?.items ?? []).map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>
        <label className="flex items-center gap-1">
          From <input type="date" className="input w-auto" value={from} onChange={(e) => { setFrom(e.target.value); reset(); }} />
        </label>
        <label className="flex items-center gap-1">
          To <input type="date" className="input w-auto" value={to} onChange={(e) => { setTo(e.target.value); reset(); }} />
        </label>
      </div>
      <div className="card mt-3 p-0">
        {log.isPending ? (
          <Spinner />
        ) : log.isError ? (
          <ProblemMessage error={log.error} className="m-3" />
        ) : log.data.items.length === 0 ? (
          <div className="p-4">
            <EmptyState>No entries.</EmptyState>
          </div>
        ) : (
          <ul className="divide-y divide-site-border">
            {log.data.items.map((e) => (
              <li key={e.id} className="flex flex-wrap items-start gap-x-3 gap-y-1 px-4 py-3 text-sm">
                <span className="w-36 shrink-0 text-site-muted">{formatDateTime(e.at)}</span>
                <span className="w-28 shrink-0 font-medium">{e.actor?.displayName ?? 'System'}</span>
                <span className="font-mono text-xs">{e.action}</span>
                <span className="min-w-0 flex-1">
                  {e.targetLabel ?? `${e.targetType} ${e.targetId}`}
                  {e.note ? <span className="block text-site-muted">“{e.note}”</span> : null}
                </span>
                {e.before !== null || e.after !== null ? (
                  <button className="btn" onClick={() => setDiff(e)}>
                    Diff
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
        )}
      </div>
      {log.data ? <Pagination page={log.data.page} size={log.data.size} total={log.data.total} onPage={setPage} /> : null}
      <Modal open={!!diff} onClose={() => setDiff(null)} title={diff ? `${diff.action} · ${diff.targetLabel ?? diff.targetType}` : 'Diff'}>
        {diff ? <DiffView entry={diff} /> : null}
      </Modal>
    </div>
  );
}
