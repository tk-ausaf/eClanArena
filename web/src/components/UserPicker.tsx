import { useEffect, useState } from 'react';
import { usePlayerSearch } from '../api/hooks';
import type { UserLite } from '../api/types';
import { Avatar } from './ui';

function useDebounced<T>(value: T, ms: number): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

/**
 * Chip list + search box. Either searches all players (GET /players/search) or filters
 * a provided candidate list (e.g. clan members).
 */
export function UserPicker({
  value,
  onChange,
  candidates,
  max,
  placeholder = 'Search players…',
}: {
  value: UserLite[];
  onChange: (users: UserLite[]) => void;
  candidates?: UserLite[];
  max?: number;
  placeholder?: string;
}) {
  const [q, setQ] = useState('');
  const [focused, setFocused] = useState(false);
  const dq = useDebounced(q, 300);
  const remote = usePlayerSearch(candidates ? '' : dq);
  const chosen = new Set(value.map((u) => u.id));
  const pool = candidates
    ? candidates.filter((u) => !q || u.displayName.toLowerCase().includes(q.toLowerCase()) || u.username.toLowerCase().includes(q.toLowerCase()))
    : remote.data ?? [];
  const results = pool.filter((u) => !chosen.has(u.id)).slice(0, 8);
  const full = max !== undefined && value.length >= max;

  return (
    <div>
      <div className="flex flex-wrap gap-1.5">
        {value.map((u) => (
          <span key={u.id} className="inline-flex items-center gap-1 rounded-full bg-gray-100 py-0.5 pl-1 pr-2 text-sm">
            <Avatar name={u.displayName} url={u.avatarUrl} size={20} />
            {u.displayName}
            <button type="button" className="ml-1 text-site-muted hover:text-site-danger" aria-label={`Remove ${u.displayName}`} onClick={() => onChange(value.filter((x) => x.id !== u.id))}>
              ✕
            </button>
          </span>
        ))}
      </div>
      {!full ? (
        <div className="relative mt-2">
          <input
            className="input"
            value={q}
            onChange={(e) => setQ(e.target.value)}
            onFocus={() => setFocused(true)}
            onBlur={() => setTimeout(() => setFocused(false), 150)}
            placeholder={placeholder}
          />
          {(q || (candidates && focused)) && results.length > 0 ? (
            <ul className="absolute z-20 mt-1 max-h-60 w-full overflow-y-auto rounded-lg border border-site-border bg-white shadow-lg">
              {results.map((u) => (
                <li key={u.id}>
                  <button
                    type="button"
                    className="flex w-full items-center gap-2 px-3 py-2 text-left text-sm hover:bg-gray-50"
                    onClick={() => {
                      onChange([...value, u]);
                      setQ('');
                    }}
                  >
                    <Avatar name={u.displayName} url={u.avatarUrl} size={24} />
                    <span className="font-medium">{u.displayName}</span>
                    <span className="text-site-muted">@{u.username}</span>
                    <span className="ml-auto text-xs text-site-muted">{Math.round(u.elo)}</span>
                  </button>
                </li>
              ))}
            </ul>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}

export { useDebounced };
