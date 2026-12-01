import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { relativeTime } from '../../app/format';
import { useMarkAllRead, useMarkRead, useNotifications } from '../../api/hooks';
import { Pagination } from '../../components/Pagination';
import { ProblemMessage } from '../../components/ProblemMessage';
import { EmptyState, Spinner, Tabs } from '../../components/ui';

export function NotificationsPage() {
  const [filter, setFilter] = useState<'all' | 'unread'>('all');
  const [page, setPage] = useState(0);
  const list = useNotifications(filter === 'unread', page);
  const markAll = useMarkAllRead();
  const markRead = useMarkRead();
  const navigate = useNavigate();

  return (
    <div className="mx-auto max-w-3xl">
      <div className="flex items-center justify-between">
        <h1 className="page-title">Notifications</h1>
        <button className="btn" disabled={markAll.isPending} onClick={() => markAll.mutate()}>
          Mark all read
        </button>
      </div>
      <div className="mt-3">
        <Tabs
          items={[
            { value: 'all', label: 'All' },
            { value: 'unread', label: `Unread${list.data ? ` ${list.data.unread}` : ''}` },
          ]}
          value={filter}
          onChange={(v) => {
            setFilter(v);
            setPage(0);
          }}
        />
      </div>
      <div className="card mt-3 p-0">
        {list.isPending ? (
          <Spinner />
        ) : list.isError ? (
          <ProblemMessage error={list.error} className="m-3" />
        ) : list.data.items.length === 0 ? (
          <div className="p-4">
            <EmptyState>Nothing here.</EmptyState>
          </div>
        ) : (
          <ul className="divide-y divide-site-border">
            {list.data.items.map((n) => (
              <li key={n.id}>
                <button
                  className="flex w-full items-center gap-3 px-4 py-3 text-left hover:bg-gray-50"
                  onClick={() => {
                    if (!n.read) markRead.mutate(n.id);
                    if (n.link) navigate(n.link);
                  }}
                >
                  <span className={`h-2 w-2 shrink-0 rounded-full ${n.read ? 'bg-transparent' : 'bg-site-accent'}`} />
                  <span className={`flex-1 text-sm ${n.read ? 'text-site-muted' : 'font-medium'}`}>{n.text}</span>
                  <span className="shrink-0 text-xs text-site-muted">{relativeTime(n.createdAt)}</span>
                  {n.link ? <span className="text-site-muted">›</span> : null}
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
      {list.data ? <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} /> : null}
    </div>
  );
}
