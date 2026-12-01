import type { ClanRole, EntryStatus, MatchStatus, ResultApproval, TournamentStatus } from '../api/types';

const ROLE_STYLE: Record<ClanRole, string> = {
  OWNER: 'bg-amber-100 text-amber-900',
  ADMIN: 'bg-indigo-100 text-indigo-900',
  HOST: 'bg-emerald-100 text-emerald-900',
  CAPTAIN: 'bg-sky-100 text-sky-900',
  MEMBER: 'bg-gray-100 text-gray-700',
};

const ROLE_LABEL: Record<ClanRole, string> = { OWNER: 'Owner', ADMIN: 'Admin', HOST: 'Host', CAPTAIN: 'Captain', MEMBER: 'Member' };

export function RoleBadge({ role }: { role: ClanRole }) {
  return <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${ROLE_STYLE[role]}`}>{ROLE_LABEL[role]}</span>;
}

export function RoleBadges({ roles }: { roles: ClanRole[] }) {
  const shown = roles.length > 1 ? roles.filter((r) => r !== 'MEMBER') : roles;
  return (
    <span className="inline-flex flex-wrap gap-1">
      {shown.map((r) => (
        <RoleBadge key={r} role={r} />
      ))}
    </span>
  );
}

const STATUS_STYLE: Record<string, string> = {
  DRAFT: 'bg-gray-100 text-gray-700',
  REGISTRATION: 'bg-sky-100 text-sky-900',
  LOCKED: 'bg-violet-100 text-violet-900',
  ONGOING: 'bg-emerald-100 text-emerald-900',
  COMPLETED: 'bg-gray-800 text-white',
  CANCELLED: 'bg-red-100 text-red-800',
  PENDING: 'bg-amber-100 text-amber-900',
  ACCEPTED: 'bg-emerald-100 text-emerald-900',
  REJECTED: 'bg-red-100 text-red-800',
  WITHDRAWN: 'bg-gray-100 text-gray-600',
  ELIMINATED: 'bg-gray-100 text-gray-600',
  SCHEDULED: 'bg-sky-100 text-sky-900',
  WALKOVER: 'bg-orange-100 text-orange-900',
  BYE: 'bg-gray-100 text-gray-600',
  VOID: 'bg-gray-100 text-gray-600',
  DISPUTED: 'bg-red-100 text-red-800',
  APPROVED: 'bg-emerald-100 text-emerald-900',
  ACTIVE: 'bg-emerald-100 text-emerald-900',
  SUSPENDED: 'bg-red-100 text-red-800',
};

function title(s: string): string {
  return s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ');
}

export function StatusPill({ status }: { status: TournamentStatus | EntryStatus | MatchStatus | string }) {
  return <span className={`whitespace-nowrap rounded-full px-2 py-0.5 text-xs font-semibold ${STATUS_STYLE[status] ?? 'bg-gray-100'}`}>{title(status)}</span>;
}

export function ApprovalBadge({ approval }: { approval: ResultApproval | null }) {
  if (!approval) return null;
  const label = approval === 'PENDING' ? 'Awaiting approval' : approval === 'DISPUTED' ? 'Disputed' : 'Approved';
  const hint =
    approval === 'APPROVED'
      ? 'Counted in standings and Elo'
      : approval === 'DISPUTED'
        ? 'Not counted yet: the tournament host settles the dispute, then the super admin approves'
        : 'Not counted in standings or Elo until the super admin approves it';
  return (
    <span title={hint} className={`rounded-full px-2 py-0.5 text-xs font-semibold ${STATUS_STYLE[approval]}`}>
      {label}
    </span>
  );
}

export function ProvisionalTag() {
  return <span className="rounded bg-gray-100 px-1.5 py-0.5 text-[10px] font-medium uppercase text-gray-600">provisional</span>;
}
