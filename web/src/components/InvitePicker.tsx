import { useState } from 'react';
import { useDirectoryClans, useDirectorySubteams } from '../api/directoryHooks';
import type { ID, ParticipantType, UserLite } from '../api/types';
import { UserPicker, useDebounced } from './UserPicker';
import { Avatar } from './ui';

export interface InviteChoice {
  refId: ID;
  name: string;
}

/**
 * Picks invitees from any clan. Players use the global player search; clans and subteams use the
 * signed-in directory search, so hosts can invite teams outside their own clan.
 */
export function InvitePicker({
  participantType,
  value,
  onChange,
  hostClanId,
  disabled,
}: {
  participantType: ParticipantType;
  value: InviteChoice[];
  onChange: (v: InviteChoice[]) => void;
  hostClanId?: ID;
  disabled?: boolean;
}) {
  if (participantType === 'PLAYER') {
    const users: UserLite[] = value.map((v) => ({ id: v.refId, username: '', displayName: v.name, avatarUrl: null, elo: 0, provisional: false }) as UserLite);
    return (
      <UserPicker
        value={users}
        onChange={(us) => onChange(us.map((u) => ({ refId: u.id, name: u.displayName })))}
        placeholder="Search players in any clan…"
      />
    );
  }
  return <TeamPicker kind={participantType} value={value} onChange={onChange} hostClanId={hostClanId} disabled={disabled} />;
}

function TeamPicker({
  kind,
  value,
  onChange,
  hostClanId,
  disabled,
}: {
  kind: 'CLAN' | 'SUBTEAM';
  value: InviteChoice[];
  onChange: (v: InviteChoice[]) => void;
  hostClanId?: ID;
  disabled?: boolean;
}) {
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const dq = useDebounced(q, 300);
  const clans = useDirectoryClans(dq, page, 20, kind === 'CLAN');
  const subteams = useDirectorySubteams(dq, page, 20, kind === 'SUBTEAM');
  const chosen = new Set(value.map((v) => v.refId));

  const rows =
    kind === 'CLAN'
      ? (clans.data?.items ?? []).map((c) => ({ id: c.id, name: c.name, sub: `${c.memberCount} members`, logo: c.logoUrl, own: c.id === hostClanId }))
      : (subteams.data?.items ?? []).map((s) => ({
          id: s.id,
          name: s.clanName ? `${s.name} (${s.clanName})` : s.name,
          sub: s.clanName ?? '',
          logo: s.clanLogoUrl,
          own: s.clanId === hostClanId,
        }));
  const data = kind === 'CLAN' ? clans.data : subteams.data;
  const loading = kind === 'CLAN' ? clans.isFetching : subteams.isFetching;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;

  const toggle = (id: ID, name: string, on: boolean) =>
    onChange(on ? [...value, { refId: id, name }] : value.filter((v) => v.refId !== id));

  return (
    <div className={disabled ? 'pointer-events-none opacity-60' : ''}>
      {value.length ? (
        <div className="mb-2 flex flex-wrap gap-1.5">
          {value.map((v) => (
            <span key={v.refId} className="inline-flex items-center gap-1 rounded-full bg-gray-100 py-0.5 pl-2 pr-2 text-sm">
              {v.name}
              <button type="button" className="ml-1 text-site-muted hover:text-site-danger" aria-label={`Remove ${v.name}`} onClick={() => toggle(v.refId, v.name, false)}>
                ✕
              </button>
            </span>
          ))}
        </div>
      ) : null}
      <input
        className="input"
        value={q}
        onChange={(e) => {
          setQ(e.target.value);
          setPage(0);
        }}
        placeholder={kind === 'CLAN' ? 'Search clans…' : 'Search subteams or their clan…'}
      />
      <ul className="mt-2 max-h-56 overflow-y-auto rounded-lg border border-site-border text-sm">
        {rows.map((r) => (
          <li key={r.id}>
            <label className="flex cursor-pointer items-center gap-2 px-3 py-1.5 hover:bg-gray-50">
              <input type="checkbox" checked={chosen.has(r.id)} onChange={(e) => toggle(r.id, r.name, e.target.checked)} />
              <Avatar name={r.name} url={r.logo} size={20} />
              <span className="font-medium">{r.name}</span>
              {r.own ? <span className="ml-auto rounded bg-clan-100 px-1.5 text-xs">your clan</span> : null}
            </label>
          </li>
        ))}
        {!loading && rows.length === 0 ? <li className="px-3 py-2 text-site-muted">No matches.</li> : null}
      </ul>
      {pages > 1 ? (
        <div className="mt-1 flex items-center justify-end gap-2 text-xs">
          <button type="button" className="btn px-2 py-0.5" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            Prev
          </button>
          <span>
            {page + 1} / {pages}
          </span>
          <button type="button" className="btn px-2 py-0.5" disabled={page + 1 >= pages} onClick={() => setPage((p) => p + 1)}>
            Next
          </button>
        </div>
      ) : null}
    </div>
  );
}
