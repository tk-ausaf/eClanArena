import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useClanTournaments } from '../../api/hooks';
import type { TournamentStatus } from '../../api/types';
import { useClanContext } from '../../layouts/ClanLayout';
import { ProblemMessage } from '../../components/ProblemMessage';
import { TournamentRow } from '../../components/TournamentRow';
import { EmptyState, Spinner, Tabs } from '../../components/ui';

type Tab = 'ongoing' | 'registration' | 'completed' | 'drafts';
const MATCH: Record<Tab, TournamentStatus[]> = {
  ongoing: ['ONGOING', 'LOCKED'],
  registration: ['REGISTRATION'],
  completed: ['COMPLETED', 'CANCELLED'],
  drafts: ['DRAFT'],
};

export function TournamentListPage() {
  const clan = useClanContext();
  const all = useClanTournaments(clan.slug);
  const [tab, setTab] = useState<Tab>('ongoing');
  const list = all.data ?? [];
  const count = (t: Tab) => list.filter((x) => MATCH[t].includes(x.status)).length;
  const tabs: { value: Tab; label: string }[] = [
    { value: 'ongoing', label: `Ongoing ${count('ongoing')}` },
    { value: 'registration', label: `Registration ${count('registration')}` },
    { value: 'completed', label: `Completed ${count('completed')}` },
  ];
  if (clan.canHost) tabs.push({ value: 'drafts', label: `Drafts ${count('drafts')}` });
  const shown = list.filter((x) => MATCH[tab].includes(x.status));

  return (
    <div>
      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-lg font-bold">Tournaments</h2>
        {clan.canHost ? (
          <Link to={`/${clan.slug}/tournaments/new`} className="btn-clan">
            + Create tournament
          </Link>
        ) : null}
      </div>
      <Tabs clan items={tabs} value={tab} onChange={setTab} />
      <div className="card mt-3 py-0">
        {all.isPending ? (
          <Spinner />
        ) : all.isError ? (
          <ProblemMessage error={all.error} className="my-3" />
        ) : shown.length === 0 ? (
          <div className="py-4">
            <EmptyState>No tournaments here.</EmptyState>
          </div>
        ) : (
          shown.map((t) => <TournamentRow key={t.id} t={t} />)
        )}
      </div>
    </div>
  );
}
