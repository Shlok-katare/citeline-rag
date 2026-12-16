import { Cpu, FileUp, LogOut, MessageSquareText, ShieldCheck, Sparkles } from 'lucide-react';
import { useAuth } from '../context/AuthContext';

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

  return (
    <header className="h-14 border-b border-white/[0.08] bg-[#060913]/90 backdrop-blur-xl sticky top-0 z-30">
      <div className="max-w-[1440px] mx-auto h-full px-4 sm:px-6 flex items-center justify-between gap-3">
        <div className="flex items-center gap-4 sm:gap-6">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-xl bg-gradient-to-br from-indigo-500 to-violet-600 flex items-center justify-center shadow-lg shadow-indigo-500/25">
              <Sparkles className="w-4 h-4 text-white" />
            </div>
            <div className="leading-tight">
              <span className="font-bold text-sm sm:text-base tracking-tight text-white">
                Enterprise<span className="text-indigo-400">RAG</span>
              </span>
              <span className="hidden lg:inline-block ml-2 text-[10px] font-mono text-slate-500">
                v1.0
              </span>
            </div>
          </div>

          <nav className="flex items-center gap-1 rounded-xl bg-slate-900/90 p-1 border border-white/[0.06]">
            <button
              type="button"
              onClick={() => onChangeTab('chat')}
              className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-semibold transition ${
                activeTab === 'chat'
                  ? 'bg-indigo-600 text-white shadow'
                  : 'text-slate-400 hover:text-white'
              }`}
            >
              <MessageSquareText className="w-3.5 h-3.5" />
              <span>Knowledge Q&amp;A</span>
            </button>

            {isAdmin && (
              <button
                type="button"
                onClick={() => onChangeTab('documents')}
                className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-xs font-semibold transition ${
                  activeTab === 'documents'
                    ? 'bg-emerald-600 text-white shadow'
                    : 'text-slate-400 hover:text-white'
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
            className="hidden md:inline-flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-slate-900/70 hover:bg-slate-800 px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-white transition"
          >
            <Cpu className="w-3.5 h-3.5 text-indigo-400" />
            <span>Architecture</span>
            <span
              className={`w-1.5 h-1.5 rounded-full ${
                health?.status === 'UP' ? 'bg-emerald-400' : 'bg-amber-400'
              }`}
            />
          </button>

          <div className="hidden sm:flex items-center gap-2.5 pl-2 border-l border-white/[0.08]">
            <div className="w-7 h-7 rounded-full bg-indigo-500/20 border border-indigo-400/30 flex items-center justify-center text-[11px] font-bold text-indigo-200">
              {initials}
            </div>
            <div className="flex flex-col leading-tight">
              <span className="text-xs font-semibold text-white">{user?.fullName}</span>
              <span className="text-[10px] text-slate-400">{user?.email}</span>
            </div>
          </div>

          <span
            className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
              isAdmin
                ? 'bg-emerald-500/15 border-emerald-500/30 text-emerald-300'
                : 'bg-indigo-500/15 border-indigo-500/30 text-indigo-300'
            }`}
          >
            <ShieldCheck className="w-3 h-3" />
            {isAdmin ? 'ADMIN' : 'USER'}
          </span>

          <button
            type="button"
            onClick={logout}
            title="Sign out"
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-slate-900 hover:bg-slate-800 px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-white transition"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span className="hidden lg:inline">Sign Out</span>
          </button>
        </div>
      </div>
    </header>
  );
}
