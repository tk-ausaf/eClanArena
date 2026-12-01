import { useEffect } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import { BRAND_NAME } from '../app/brand';
import { RequireSuperAdmin } from '../app/guards';

export function AdminLayout() {
  useEffect(() => {
    document.title = `Admin · ${BRAND_NAME}`;
  }, []);
  const tab = ({ isActive }: { isActive: boolean }) =>
    `whitespace-nowrap border-b-2 px-3 py-2 text-sm font-medium ${isActive ? 'border-site-danger text-site-danger' : 'border-transparent text-site-muted hover:text-site-text'}`;
  return (
    <RequireSuperAdmin>
      <div className="min-h-screen bg-site-bg">
        <header className="border-b border-site-border bg-white">
          <div className="mx-auto flex h-14 max-w-6xl items-center gap-3 px-4">
            <Link to="/" className="font-extrabold">
              {BRAND_NAME} Admin
            </Link>
            <span className="rounded bg-site-danger px-2 py-0.5 text-xs font-bold uppercase text-white">Admin</span>
            <Link to="/" className="btn-link ml-auto">
              Back to site
            </Link>
          </div>
          <nav className="mx-auto flex max-w-6xl gap-1 overflow-x-auto px-4">
            <NavLink to="/admin/clans" end className={tab}>
              Clans
            </NavLink>
            <NavLink to="/admin/results" className={tab}>
              Results
            </NavLink>
            <NavLink to="/admin/audit" className={tab}>
              Audit log
            </NavLink>
          </nav>
        </header>
        <main className="mx-auto max-w-6xl px-4 py-6">
          <Outlet />
        </main>
      </div>
    </RequireSuperAdmin>
  );
}
