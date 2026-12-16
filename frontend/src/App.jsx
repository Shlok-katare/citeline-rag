import { useEffect, useState } from 'react';
import { Loader2 } from 'lucide-react';
import { healthApi } from './api/client';
import { AuthProvider, useAuth } from './context/AuthContext';
import AuthScreen from './components/AuthScreen';
import Navbar from './components/Navbar';
import ChatWorkspace from './components/ChatWorkspace';
import AdminDocumentsPanel from './components/AdminDocumentsPanel';
import ArchitectureModal from './components/ArchitectureModal';

function DashboardRouter() {
  const { isAuthenticated, isAdmin, initializing } = useAuth();
  const [activeTab, setActiveTab] = useState('chat');
  const [archOpen, setArchOpen] = useState(false);
  const [health, setHealth] = useState(null);

  useEffect(() => {
    if (!isAdmin && activeTab === 'documents') {
      setActiveTab('chat');
    }
  }, [isAdmin, activeTab]);

  useEffect(() => {
    if (!isAuthenticated) return;
    healthApi
      .check()
      .then(setHealth)
      .catch(() => setHealth({ status: 'OFFLINE' }));
  }, [isAuthenticated]);

  if (initializing) {
    return (
      <div className="min-h-screen bg-[#09090B] flex items-center justify-center">
        <div className="flex items-center gap-2.5 text-zinc-400 text-sm">
          <Loader2 className="w-4 h-4 animate-spin text-zinc-300" />
          <span>Validating session...</span>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return <AuthScreen />;
  }

  return (
    <div className="min-h-screen bg-[#060913] bg-grid-pattern text-slate-100">
      <Navbar
        activeTab={activeTab}
        onChangeTab={setActiveTab}
        health={health}
        onOpenArchitecture={() => setArchOpen(true)}
      />
      <main>
        {activeTab === 'documents' && isAdmin ? (
          <AdminDocumentsPanel />
        ) : (
          <ChatWorkspace health={health} />
        )}
      </main>
      <ArchitectureModal open={archOpen} onClose={() => setArchOpen(false)} health={health} />
    </div>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <DashboardRouter />
    </AuthProvider>
  );
}
