import type { ReactElement } from 'react';
import { createBrowserRouter, Navigate } from 'react-router-dom';
import { SiteLayout } from '../layouts/SiteLayout';
import { ClanLayout } from '../layouts/ClanLayout';
import { AdminLayout } from '../layouts/AdminLayout';
import { RequireAuth } from './guards';
import { SignupPage } from '../pages/SignupPage';
import { LoginPage } from '../pages/LoginPage';
import { WelcomePage } from '../pages/WelcomePage';
import { HomePage } from '../pages/HomePage';
import { ClanDirectoryPage } from '../pages/ClanDirectoryPage';
import { PlayerProfilePage } from '../pages/PlayerProfilePage';
import { NotificationsPage } from '../pages/NotificationsPage';
import { SettingsPage } from '../pages/SettingsPage';
import { ResetPasswordPage } from '../pages/ResetPasswordPage';
import { InviteClaimPage } from '../pages/InviteClaimPage';
import { GlobalLeaderboardPage } from '../pages/GlobalLeaderboardPage';
import { ClanHomePage } from '../pages/ClanHomePage';
import { ClanMembersPage } from '../pages/ClanMembersPage';
import { SubteamPage } from '../pages/SubteamPage';
import { ClanLeaderboardPage } from '../pages/ClanLeaderboardPage';
import { ManageRequestsPage } from '../pages/ManageRequestsPage';
import { ManageMembersPage } from '../pages/ManageMembersPage';
import { ManageTeamsPage } from '../pages/ManageTeamsPage';
import { ClanSettingsPage } from '../pages/ClanSettingsPage';
import { TournamentListPage } from '../pages/TournamentListPage';
import { CreateTournamentPage } from '../pages/CreateTournamentPage';
import { TournamentPage } from '../pages/TournamentPage';
import { TournamentAdminPage } from '../pages/TournamentAdminPage';
import { EditTournamentPage } from '../pages/EditTournamentPage';
import { LineupPage } from '../pages/LineupPage';
import { RecordResultPage } from '../pages/RecordResultPage';
import { AdminClansPage } from '../pages/AdminClansPage';
import { AdminRegisterClanPage } from '../pages/AdminRegisterClanPage';
import { AdminResultsPage } from '../pages/AdminResultsPage';
import { AdminAuditPage } from '../pages/AdminAuditPage';
import { NotFoundPage } from '../pages/NotFoundPage';

const authed = (el: ReactElement) => <RequireAuth>{el}</RequireAuth>;

/**
 * Fixed routes are declared alongside /:clanSlug; React Router ranks static segments above
 * dynamic ones, so /clans, /leaderboard etc. always win. Clan slugs also exclude these words.
 */
export const router = createBrowserRouter([
  {
    path: '/admin',
    element: <AdminLayout />,
    children: [
      { index: true, element: <Navigate to="/admin/clans" replace /> },
      { path: 'clans', element: <AdminClansPage /> },
      { path: 'clans/new', element: <AdminRegisterClanPage /> },
      { path: 'results', element: <AdminResultsPage /> },
      { path: 'audit', element: <AdminAuditPage /> },
    ],
  },
  {
    path: '/',
    element: <SiteLayout />,
    children: [
      { index: true, element: <HomePage /> }, // P4
      { path: 'signup', element: <SignupPage /> }, // P1
      { path: 'login', element: <LoginPage /> }, // P2
      { path: 'welcome', element: authed(<WelcomePage />) }, // P3
      { path: 'clans', element: <ClanDirectoryPage /> }, // P5
      { path: 'players/:username', element: <PlayerProfilePage /> }, // P6
      { path: 'notifications', element: authed(<NotificationsPage />) }, // P7
      { path: 'settings', element: authed(<SettingsPage />) }, // P8
      { path: 'leaderboard', element: <GlobalLeaderboardPage /> }, // G1
      { path: 'reset-password', element: <ResetPasswordPage /> },
      { path: 'invite/:token', element: <InviteClaimPage /> },
      {
        path: ':clanSlug',
        element: <ClanLayout />,
        children: [
          { index: true, element: <ClanHomePage /> }, // C1
          { path: 'members', element: <ClanMembersPage /> }, // C2
          { path: 'teams/:team', element: <SubteamPage /> }, // C3
          { path: 'leaderboard', element: <ClanLeaderboardPage /> }, // C4
          { path: 'manage', element: <Navigate to="requests" replace /> },
          { path: 'manage/requests', element: authed(<ManageRequestsPage />) }, // C5
          { path: 'manage/members', element: authed(<ManageMembersPage />) }, // C6
          { path: 'manage/teams', element: authed(<ManageTeamsPage />) }, // C7
          { path: 'manage/settings', element: authed(<ClanSettingsPage />) }, // C8
          { path: 'tournaments', element: <TournamentListPage /> }, // T1
          { path: 'tournaments/new', element: authed(<CreateTournamentPage />) }, // T2
          { path: 'tournaments/:t', element: <TournamentPage /> }, // T3
          { path: 'tournaments/:t/admin', element: authed(<TournamentAdminPage />) }, // T4
          { path: 'tournaments/:t/edit', element: authed(<EditTournamentPage />) }, // T4b: edit settings before the lock
          { path: 'tournaments/:t/matches/:matchId/lineup', element: authed(<LineupPage />) }, // T5
          { path: 'tournaments/:t/matches/:matchId/result', element: authed(<RecordResultPage />) }, // T6
          { path: '*', element: <NotFoundPage /> },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]);
