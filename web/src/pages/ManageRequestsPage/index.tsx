import { useState } from 'react';
import { relativeTime } from '../../app/format';
import { useDecideJoinRequest, useJoinRequests, useSubteams } from '../../api/hooks';
import type { JoinRequest } from '../../api/types';
import { ManageTabs, RequireClanManager, useClanContext } from '../../layouts/ClanLayout';
import { ProblemMessage } from '../../components/ProblemMessage';
import { Avatar, EmptyState, Modal, Spinner } from '../../components/ui';

export function ManageRequestsPage() {
  const clan = useClanContext();
  const reqs = useJoinRequests(clan.slug);
  const subteams = useSubteams(clan.slug);
  const decide = useDecideJoinRequest(clan.slug);
  const [approving, setApproving] = useState<JoinRequest | null>(null);
  const [subteamId, setSubteamId] = useState('');
  const pending = reqs.data?.length ?? 0;

  return (
    <RequireClanManager clan={clan}>
      <ManageTabs clan={clan} pending={pending} />
      <div className="card">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="section-title mb-0">Join requests</h2>
          <span className="text-sm text-site-muted">{pending} pending</span>
        </div>
        <ProblemMessage error={decide.error} className="mb-2" />
        {reqs.isPending ? (
          <Spinner />
        ) : reqs.isError ? (
          <ProblemMessage error={reqs.error} />
        ) : reqs.data.length === 0 ? (
          <EmptyState>No pending requests.</EmptyState>
        ) : (
          <ul className="divide-y divide-site-border">
            {reqs.data.map((r) => (
              <li key={r.id} className="flex flex-wrap items-start gap-3 py-3">
                <Avatar name={r.user.displayName} url={r.user.avatarUrl} size={40} />
                <div className="min-w-0 flex-1">
                  <div className="font-semibold">
                    {r.user.displayName} <span className="font-normal text-site-muted">@{r.user.username}</span>
                  </div>
                  <div className="text-xs text-site-muted">
                    Elo {Math.round(r.user.elo)} · {r.user.otherClans.length ? r.user.otherClans.map((c) => c.name).join(', ') : 'no clans'}
                  </div>
                  <p className="mt-1 text-sm">{r.message ? `“${r.message}”` : <span className="text-site-muted">No message</span>}</p>
                  <div className="text-xs text-site-muted">{relativeTime(r.createdAt)}</div>
                </div>
                <div className="flex gap-2">
                  <button className="btn-clan" disabled={decide.isPending} onClick={() => { setSubteamId(''); setApproving(r); }}>
                    Approve
                  </button>
                  <button className="btn" disabled={decide.isPending} onClick={() => decide.mutate({ id: r.id, decision: 'DECLINE' })}>
                    Decline
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
      <Modal open={!!approving} onClose={() => setApproving(null)} title={`Approve ${approving?.user.displayName ?? ''}`}>
        <label className="label" htmlFor="st">
          Add to a subteam (optional)
        </label>
        <select id="st" className="input" value={subteamId} onChange={(e) => setSubteamId(e.target.value)}>
          <option value="">No subteam</option>
          {(subteams.data ?? []).map((s) => (
            <option key={s.id} value={s.id}>
              {s.name}
            </option>
          ))}
        </select>
        <p className="hint">The player is notified either way.</p>
        <div className="mt-4 flex justify-end gap-2">
          <button className="btn" onClick={() => setApproving(null)}>
            Cancel
          </button>
          <button
            className="btn-clan"
            disabled={decide.isPending}
            onClick={() =>
              approving &&
              decide.mutate({ id: approving.id, decision: 'APPROVE', subteamId: subteamId || null }, { onSuccess: () => setApproving(null) })
            }
          >
            Approve
          </button>
        </div>
      </Modal>
    </RequireClanManager>
  );
}
