import { Cpu, FileUp, LogOut, MessageSquareText, ShieldCheck } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import CitelineLogo from './CitelineLogo';

function getInitials(name, email) {
  if (name && name.trim()) {
    const parts = name.trim().split(/\s+/);
    return ((parts[0]?.[0] || '') + (parts[1]?.[0] || '')).toUpperCase() || 'U';
  }
  return (email?.[0] || 'U').toUpperCase();
}

export default function Navbar({ activeTab, onChangeTab, health, onOpenArchitecture }) {
  const { user, isAdmin, logout } = useAuth();
  const initials = getInitials(user?.fullName, user?.email);

  const healthDot =
    health?.status === 'UP'
      ? 'bg-emerald-400'
      : health?.status === 'DEGRADED'
      ? 'bg-amber-400'
      : 'bg-red-400';

  return (
    <header className="h-14 border-b border-zinc-800/80 bg-[#09090B]/95 backdrop-blur-xl sticky top-0 z-30">
      <div className="max-w-[1440px] mx-auto h-full px-4 sm:px-6 flex items-center justify-between gap-3">
        <div className="flex items-center gap-4 sm:gap-6">
          <div className="flex items-center gap-2.5">
            <CitelineLogo />
            <span className="font-semibold text-sm sm:text-base tracking-tight text-zinc-100">
              Citeline
            </span>
          </div>

          <nav className="flex items-center gap-1 rounded-xl bg-zinc-900/90 p-1 border border-zinc-800">
            <button
              type="button"
              onClick={() => onChangeTab('chat')}
              className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                activeTab === 'chat'
                  ? 'bg-[#14b8a6] text-zinc-950'
                  : 'text-zinc-300 hover:text-zinc-100'
              }`}
            >
              <MessageSquareText className="w-3.5 h-3.5" />
              <span>Knowledge Q&amp;A</span>
            </button>

            {isAdmin && (
              <button
                type="button"
                onClick={() => onChangeTab('documents')}
                className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                  activeTab === 'documents'
                    ? 'bg-[#14b8a6] text-zinc-950'
                    : 'text-zinc-300 hover:text-zinc-100'
                }`}
              >
                <FileUp className="w-3.5 h-3.5" />
                <span>Document Vault</span>
              </button>
            )}
          </nav>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={onOpenArchitecture}
            className="hidden md:inline-flex items-center gap-1.5 rounded-lg border border-zinc-800 bg-zinc-900 hover:bg-zinc-800 px-2.5 py-1.5 text-xs font-medium text-zinc-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
          >
            <Cpu className="w-3.5 h-3.5 text-[#14b8a6]" />
            <span>Architecture</span>
            <span className={`w-1.5 h-1.5 rounded-full ${healthDot}`} />
          </button>

          <div className="hidden sm:flex items-center gap-2.5 pl-2 border-l border-zinc-800">
            <div className="w-7 h-7 rounded-full bg-[#14b8a6]/15 border border-[#14b8a6]/40 flex items-center justify-center text-[11px] font-bold text-[#5eead4]">
              {initials}
            </div>
            <div className="flex flex-col leading-tight">
              <span className="text-xs font-semibold text-zinc-100">{user?.fullName}</span>
              <span className="text-[10px] text-zinc-400">{user?.email}</span>
            </div>
          </div>

          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold border bg-[#14b8a6]/10 border-[#14b8a6]/30 text-[#5eead4]">
            <ShieldCheck className="w-3 h-3" />
            {isAdmin ? 'ADMIN' : 'USER'}
          </span>

          <button
            type="button"
            onClick={logout}
            title="Sign out"
            className="inline-flex items-center gap-1.5 rounded-lg border border-zinc-800 bg-zinc-900 hover:bg-zinc-800 px-2.5 py-1.5 text-xs font-medium text-zinc-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span className="hidden lg:inline">Sign Out</span>
          </button>
        </div>
      </div>
    </header>
  );
}
