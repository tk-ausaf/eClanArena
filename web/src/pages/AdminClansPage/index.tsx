import { useState } from 'react';
import { Link } from 'react-router-dom';
import { formatDate } from '../../app/format';
import { slugify } from '../../app/reserved';
import { useAdminClans, useAdminSetClanStatus, useAdminTransferOwner, useAdminUpdateClan, useAdminUploadLogo } from '../../api/hooks';
import type { AdminClan } from '../../api/types';
import { ClanCrest } from '../../components/ClanCrest';
import { ColourPicker } from '../../components/ColourPicker';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { StatusPill } from '../../components/badges';
import { useDebounced } from '../../components/UserPicker';
import { Confirm, Modal, Spinner } from '../../components/ui';

type Dialog = { kind: 'edit' | 'slug' | 'owner' | 'status'; clan: AdminClan } | null;

function EditDialog({ clan, onClose }: { clan: AdminClan; onClose: () => void }) {
  const update = useAdminUpdateClan();
  const logo = useAdminUploadLogo();
  const [name, setName] = useState(clan.name);
  const [primary, setPrimary] = useState(clan.theme.primary);
  const [secondary, setSecondary] = useState(clan.theme.secondary);
  return (
    <Modal open onClose={onClose} title={`Edit ${clan.name}`}>
      <div className="space-y-3">
        <label className="block">
          <span className="label">Name</span>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        <div className="flex flex-wrap gap-4">
          <ColourPicker label="Primary" value={primary} onChange={setPrimary} />
          <ColourPicker label="Secondary" value={secondary} onChange={setSecondary} />
        </div>
        <label className="block">
          <span className="label">Logo</span>
          <input type="file" accept="image/png,image/jpeg" onChange={(e) => { const f = e.target.files?.[0]; if (f) logo.mutate({ id: clan.id, file: f }); }} />
        </label>
        <ProblemMessage error={update.error || logo.error} />
        <div className="flex justify-end gap-2">
          <button className="btn" onClick={onClose}>
            Cancel
          </button>
          <button className="btn-primary" disabled={update.isPending} onClick={() => update.mutate({ id: clan.id, body: { name, theme: { primary, secondary } } }, { onSuccess: onClose })}>
            Save
          </button>
        </div>
      </div>
    </Modal>
  );
}

function SlugDialog({ clan, onClose }: { clan: AdminClan; onClose: () => void }) {
  const update = useAdminUpdateClan();
  const [slug, setSlug] = useState(clan.slug);
  return (
    <Modal open onClose={onClose} title="Change slug">
      <p className="mb-2 text-sm text-amber-800">Old links to /{clan.slug} will stop working.</p>
      <input className="input" value={slug} onChange={(e) => setSlug(slugify(e.target.value))} />
      <ProblemMessage error={update.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button className="btn-primary" disabled={update.isPending || slug.length < 2 || slug === clan.slug} onClick={() => update.mutate({ id: clan.id, body: { slug } }, { onSuccess: onClose })}>
          Change slug
        </button>
      </div>
    </Modal>
  );
}

function OwnerDialog({ clan, onClose }: { clan: AdminClan; onClose: () => void }) {
  const transfer = useAdminTransferOwner();
  const [username, setUsername] = useState('');
  return (
    <Modal open onClose={onClose} title="Transfer owner">
      <p className="mb-2 text-sm text-site-muted">Current owner: {clan.owner?.displayName ?? 'invite pending'}</p>
      <input className="input" placeholder="new owner's username" value={username} onChange={(e) => setUsername(e.target.value.replace(/^@/, ''))} />
      <ProblemMessage error={transfer.error} className="mt-2" />
      <div className="mt-3 flex justify-end gap-2">
        <button className="btn" onClick={onClose}>
          Cancel
        </button>
        <button className="btn-primary" disabled={transfer.isPending || username.length < 3} onClick={() => transfer.mutate({ id: clan.id, username }, { onSuccess: onClose })}>
          Transfer
        </button>
      </div>
    </Modal>
  );
}

/** A1 */
export function AdminClansPage() {
  const [q, setQ] = useState('');
  const dq = useDebounced(q, 300);
  const [page, setPage] = useState(0);
  const clans = useAdminClans(dq, page);
  const setStatus = useAdminSetClanStatus();
  const [menu, setMenu] = useState<string | null>(null);
  const [dialog, setDialog] = useState<Dialog>(null);

  return (
    <div>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="page-title flex-1">Clans {clans.data ? `(${clans.data.total})` : ''}</h1>
        <input className="input max-w-[14rem]" placeholder="Search" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <Link to="/admin/clans/new" className="btn-primary">
          + Register clan
        </Link>
      </div>
      <div className="card mt-4 overflow-x-auto p-0">
        {clans.isPending ? (
          <Spinner />
        ) : clans.isError ? (
          <ProblemMessage error={clans.error} className="m-3" />
        ) : (
          <table className="table min-w-[640px]">
            <thead>
              <tr>
                <th className="pl-3">Clan</th>
                <th>Owner</th>
                <th className="text-right">Members</th>
                <th>Status</th>
                <th>Created</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {clans.data.items.map((c) => (
                <tr key={c.id}>
                  <td className="pl-3">
                    <Link to={`/${c.slug}`} className="flex items-center gap-2 font-medium hover:underline">
                      <ClanCrest name={c.name} theme={c.theme} size={24} />
                      {c.name}
                    </Link>
                  </td>
                  <td>{c.owner ? c.owner.displayName : <span className="text-site-muted">(invite pending)</span>}</td>
                  <td className="text-right">{c.memberCount}</td>
                  <td>
                    <StatusPill status={c.status} />
                  </td>
                  <td>{formatDate(c.createdAt)}</td>
                  <td className="relative pr-3 text-right">
                    <button className="btn px-2" aria-label="Clan actions" onClick={() => setMenu(menu === c.id ? null : c.id)}>
                      ⋯
                    </button>
                    {menu === c.id ? (
                      <div className="absolute right-3 z-20 mt-1 w-44 rounded-lg border border-site-border bg-white py-1 text-left shadow-lg" onClick={() => setMenu(null)}>
                        <button className="block w-full px-3 py-2 text-sm hover:bg-gray-50" onClick={() => setDialog({ kind: 'edit', clan: c })}>Edit</button>
                        <button className="block w-full px-3 py-2 text-sm hover:bg-gray-50" onClick={() => setDialog({ kind: 'slug', clan: c })}>Change slug</button>
                        <button className="block w-full px-3 py-2 text-sm hover:bg-gray-50" onClick={() => setDialog({ kind: 'owner', clan: c })}>Transfer owner</button>
                        <button className="block w-full px-3 py-2 text-sm text-site-danger hover:bg-gray-50" onClick={() => setDialog({ kind: 'status', clan: c })}>
                          {c.status === 'ACTIVE' ? 'Suspend' : 'Reactivate'}
                        </button>
                      </div>
                    ) : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {clans.data ? <Pagination page={clans.data.page} size={clans.data.size} total={clans.data.total} onPage={setPage} /> : null}
      <ProblemMessage error={setStatus.error} className="mt-3" />

      {dialog?.kind === 'edit' ? <EditDialog clan={dialog.clan} onClose={() => setDialog(null)} /> : null}
      {dialog?.kind === 'slug' ? <SlugDialog clan={dialog.clan} onClose={() => setDialog(null)} /> : null}
      {dialog?.kind === 'owner' ? <OwnerDialog clan={dialog.clan} onClose={() => setDialog(null)} /> : null}
      <Confirm
        open={dialog?.kind === 'status'}
        title={dialog?.clan.status === 'ACTIVE' ? `Suspend ${dialog?.clan.name}?` : `Reactivate ${dialog?.clan.name}?`}
        message={
          dialog?.clan.status === 'ACTIVE'
            ? 'Suspending hides the clan page and pauses its tournaments. Members keep their accounts and ratings.'
            : 'The clan page and its tournaments become visible again.'
        }
        danger={dialog?.clan.status === 'ACTIVE'}
        confirmLabel={dialog?.clan.status === 'ACTIVE' ? 'Suspend' : 'Reactivate'}
        busy={setStatus.isPending}
        onClose={() => setDialog(null)}
        onConfirm={() =>
          dialog && setStatus.mutate({ id: dialog.clan.id, status: dialog.clan.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE' }, { onSettled: () => setDialog(null) })
        }
      />
    </div>
  );
}
