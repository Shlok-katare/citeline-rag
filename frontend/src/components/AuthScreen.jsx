import { useEffect, useState } from 'react';
import { Check, Eye, EyeOff, FileText, Loader2, Lock, Mail, User } from 'lucide-react';
import { healthApi } from '../api/client';
import { useAuth } from '../context/AuthContext';
import CitelineLogo from './CitelineLogo';
import SystemHealthModal from './SystemHealthModal';

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const FEATURE_BULLETS = [
  'Page-level citations linked directly to source PDFs',
  'Role-based access enforced at retrieval time',
  'Answers generated only from your uploaded documents',
];

export default function AuthScreen() {
  const { login, register } = useAuth();
  const [mode, setMode] = useState('login');
  const [showPassword, setShowPassword] = useState(false);
  const [keepSignedIn, setKeepSignedIn] = useState(true);
  const [forgotNotice, setForgotNotice] = useState(false);
  const [healthModalOpen, setHealthModalOpen] = useState(false);
  const [form, setForm] = useState({
    fullName: '',
    email: '',
    password: '',
    role: 'ROLE_USER',
    adminSecret: '',
  });
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [health, setHealth] = useState({ checking: true, status: 'DOWN', info: null });

  const checkHealth = () => {
    setHealth((prev) => ({ ...prev, checking: true }));
    healthApi
      .check()
      .then((data) => {
        setHealth({
          checking: false,
          status: data?.status || 'UP',
          info: data,
        });
      })
      .catch(() => {
        setHealth({ checking: false, status: 'DOWN', info: null });
      });
  };

  useEffect(() => {
    checkHealth();
  }, []);

  const switchMode = (nextMode) => {
    setMode(nextMode);
    setErrorMessage('');
    setFieldErrors({});
    setForgotNotice(false);
  };

  const handleChange = (field) => (event) => {
    const value = event.target.value;
    setForm((prev) => ({ ...prev, [field]: value }));
    if (errorMessage) {
      setErrorMessage('');
    }
    if (fieldErrors[field]) {
      setFieldErrors((prev) => {
        const next = { ...prev };
        delete next[field];
        return next;
      });
    }
  };

  const fillDemoCredentials = (demoEmail, demoPassword) => {
    setErrorMessage('');
    setFieldErrors({});
    setForgotNotice(false);
    setForm((prev) => ({
      ...prev,
      email: demoEmail,
      password: demoPassword,
    }));
  };

  const validateClientForm = () => {
    const errors = {};
    const trimmedEmail = form.email.trim();

    if (mode === 'register') {
      const trimmedName = form.fullName.trim();
      if (!trimmedName) {
        errors.fullName = 'Full name is required.';
      } else if (trimmedName.length < 2) {
        errors.fullName = 'Full name must be at least 2 characters.';
      }
    }

    if (!trimmedEmail) {
      errors.email = 'Work email is required.';
    } else if (!EMAIL_REGEX.test(trimmedEmail)) {
      errors.email = 'Enter a valid email address.';
    }

    if (!form.password) {
      errors.password = 'Password is required.';
    } else if (mode === 'register' && form.password.length < 8) {
      errors.password = 'Password must be at least 8 characters.';
    }

    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    setErrorMessage('');

    if (!validateClientForm()) {
      return;
    }

    setSubmitting(true);

    try {
      if (mode === 'login') {
        await login({
          email: form.email.trim(),
          password: form.password,
        });
      } else {
        await register({
          fullName: form.fullName.trim(),
          email: form.email.trim(),
          password: form.password,
          role: form.role,
          adminSecret: form.role === 'ROLE_ADMIN' ? form.adminSecret || null : null,
        });
      }
    } catch (err) {
      setErrorMessage(err.message || 'Authentication failed');
      if (err.validationErrors) {
        setFieldErrors(err.validationErrors);
      }
    } finally {
      setSubmitting(false);
    }
  };

  const inputBase =
    'w-full rounded-lg bg-[#18181B] border text-sm text-zinc-100 placeholder-zinc-500 transition focus:outline-none focus:ring-2';
  const inputNormal = 'border-zinc-800 focus:border-[#14b8a6] focus:ring-[#14b8a6]/35';
  const inputError = 'border-red-500/70 focus:border-red-500 focus:ring-red-500/30';

  const statusDot = health.checking
    ? 'bg-zinc-400 animate-pulse'
    : health.status === 'UP'
    ? 'bg-emerald-500'
    : health.status === 'DEGRADED'
    ? 'bg-amber-400'
    : 'bg-red-500';

  const statusText = health.checking
    ? 'Checking status...'
    : health.status === 'UP'
    ? 'System Operational'
    : health.status === 'DEGRADED'
    ? 'System Degraded'
    : 'Backend Offline';

  return (
    <div className="min-h-screen w-full bg-[#09090B] text-zinc-100 flex flex-col items-center justify-center px-4 py-8">
      <div className="w-full max-w-[1000px] mx-auto space-y-4">
        {/* Minimal Brand Header */}
        <header className="flex items-center px-1">
          <div className="flex items-center gap-2.5">
            <CitelineLogo />
            <span className="font-semibold text-base tracking-tight text-zinc-100">Citeline</span>
          </div>
        </header>

        {/* Main Auth Card */}
        <div className="bg-[#121215] border border-zinc-800/80 rounded-2xl overflow-hidden grid grid-cols-1 md:grid-cols-12">
          {/* Left Panel: Grounded Q&A Preview + Feature Bullets (hidden below 768px) */}
          <aside className="hidden md:flex md:col-span-5 border-r border-zinc-800/80 p-7 flex-col justify-between gap-6">
            <div>
              <h1 className="text-xl font-semibold tracking-tight text-zinc-100">
                Enterprise Knowledge Retrieval
              </h1>
              <p className="mt-1.5 text-xs text-zinc-300 leading-relaxed">
                Search internal PDFs with verifiable, page-level citations.
              </p>

              {/* Static Grounded Q&A Preview Card */}
              <div className="mt-5 bg-[#0C0C0E] border border-zinc-800/80 rounded-xl p-4">
                <div className="text-xs text-zinc-200 font-medium leading-snug pb-2.5 border-b border-zinc-800/70">
                  &ldquo;What is the approval threshold for vendor contracts over $50k?&rdquo;
                </div>

                <p className="mt-3 text-xs text-zinc-300 leading-relaxed">
                  Contracts exceeding <span className="text-zinc-100 font-medium">$50,000</span>{' '}
                  require dual sign-off from Department VP and Finance Controller prior to
                  execution. Competitive three-vendor bidding is mandatory unless waived under
                  sole-source rules.
                </p>

                <div className="flex flex-wrap gap-2 mt-3">
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#14b8a6]/10 text-[#5eead4] border border-[#14b8a6]/30 font-mono text-[11px]">
                    <FileText className="w-2.5 h-2.5 text-[#14b8a6]" />
                    Q3_Procurement_Policy.pdf · p. 14
                  </span>
                  <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[#14b8a6]/10 text-[#5eead4] border border-[#14b8a6]/30 font-mono text-[11px]">
                    <FileText className="w-2.5 h-2.5 text-[#14b8a6]" />
                    Finance_SOP.pdf · p. 6
                  </span>
                </div>

                <div className="mt-3 pt-2.5 border-t border-zinc-800/70 text-[11px] text-zinc-400">
                  Citations verified against retrieved passages
                </div>
              </div>
            </div>

            <ul className="space-y-2 border-t border-zinc-800/70 pt-4">
              {FEATURE_BULLETS.map((bullet) => (
                <li key={bullet} className="flex items-start gap-2 text-xs text-zinc-300">
                  <span className="w-1.5 h-1.5 rounded-full bg-[#14b8a6] mt-1.5 shrink-0" />
                  <span>{bullet}</span>
                </li>
              ))}
            </ul>
          </aside>

          {/* Right Panel: Sign In / Create Account */}
          <main className="md:col-span-7 p-6 sm:p-8 flex flex-col justify-center">
            <div className="bg-zinc-900/90 border border-zinc-800 p-1 rounded-lg flex">
              <button
                type="button"
                onClick={() => switchMode('login')}
                className={`flex-1 py-1.5 text-xs font-medium rounded-md transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                  mode === 'login'
                    ? 'bg-zinc-800 text-zinc-100'
                    : 'text-zinc-300 hover:text-zinc-100'
                }`}
              >
                Sign In
              </button>
              <button
                type="button"
                onClick={() => switchMode('register')}
                className={`flex-1 py-1.5 text-xs font-medium rounded-md transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                  mode === 'register'
                    ? 'bg-zinc-800 text-zinc-100'
                    : 'text-zinc-300 hover:text-zinc-100'
                }`}
              >
                Create Account
              </button>
            </div>

            <div className="mt-5">
              <h2 className="text-base font-semibold tracking-tight text-zinc-100">
                {mode === 'login' ? 'Sign in to workspace' : 'Create workspace account'}
              </h2>
              <p className="mt-1 text-xs text-zinc-300">
                Enter your credentials to access your organization&apos;s knowledge base.
              </p>
            </div>

            <form onSubmit={handleSubmit} noValidate className="mt-5 space-y-3.5">
              {mode === 'register' && (
                <div>
                  <label htmlFor="auth-full-name" className="block text-xs font-medium text-zinc-200 mb-1.5">
                    Full Name
                  </label>
                  <div className="relative">
                    <User className="w-4 h-4 text-zinc-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      id="auth-full-name"
                      type="text"
                      value={form.fullName}
                      onChange={handleChange('fullName')}
                      placeholder="Priya Sharma"
                      aria-invalid={Boolean(fieldErrors.fullName)}
                      className={`${inputBase} ${
                        fieldErrors.fullName ? inputError : inputNormal
                      } pl-9 pr-3 py-2`}
                    />
                  </div>
                  {fieldErrors.fullName && (
                    <p className="mt-1 text-xs text-red-400">{fieldErrors.fullName}</p>
                  )}
                </div>
              )}

              <div>
                <label htmlFor="auth-email" className="block text-xs font-medium text-zinc-200 mb-1.5">
                  Work Email
                </label>
                <div className="relative">
                  <Mail className="w-4 h-4 text-zinc-400 absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    id="auth-email"
                    type="email"
                    value={form.email}
                    onChange={handleChange('email')}
                    placeholder="name@company.com"
                    aria-invalid={Boolean(fieldErrors.email)}
                    className={`${inputBase} ${
                      fieldErrors.email || (errorMessage && mode === 'login')
                        ? inputError
                        : inputNormal
                    } pl-9 pr-3 py-2`}
                  />
                </div>
                {fieldErrors.email && (
                  <p className="mt-1 text-xs text-red-400">{fieldErrors.email}</p>
                )}
              </div>

              <div>
                <div className="flex items-center justify-between mb-1.5">
                  <label htmlFor="auth-password" className="block text-xs font-medium text-zinc-200">
                    Password
                  </label>
                  {mode === 'login' && (
                    <button
                      type="button"
                      onClick={() => setForgotNotice((prev) => !prev)}
                      className="text-xs text-[#2dd4bf] hover:text-[#5eead4] rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
                    >
                      Forgot password?
                    </button>
                  )}
                </div>
                <div className="relative">
                  <Lock className="w-4 h-4 text-zinc-400 absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    id="auth-password"
                    type={showPassword ? 'text' : 'password'}
                    value={form.password}
                    onChange={handleChange('password')}
                    placeholder={mode === 'register' ? 'Minimum 8 characters' : '••••••••'}
                    aria-invalid={Boolean(fieldErrors.password)}
                    className={`${inputBase} ${
                      fieldErrors.password || (errorMessage && mode === 'login')
                        ? inputError
                        : inputNormal
                    } pl-9 pr-9 py-2`}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 text-zinc-400 hover:text-zinc-200 rounded p-0.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
                {fieldErrors.password && (
                  <p className="mt-1 text-xs text-red-400">{fieldErrors.password}</p>
                )}
                {forgotNotice && mode === 'login' && (
                  <p className="mt-1.5 text-xs text-zinc-300">
                    Contact your workspace administrator or switch to Create Account.
                  </p>
                )}
              </div>

              {mode === 'login' && (
                <label className="inline-flex items-center gap-2 cursor-pointer select-none">
                  <span className="relative inline-flex items-center justify-center">
                    <input
                      type="checkbox"
                      checked={keepSignedIn}
                      onChange={(e) => setKeepSignedIn(e.target.checked)}
                      className="peer appearance-none h-3.5 w-3.5 rounded bg-[#18181B] border border-zinc-700 checked:bg-[#14b8a6] checked:border-[#14b8a6] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] focus-visible:ring-offset-1 focus-visible:ring-offset-[#121215] transition cursor-pointer"
                    />
                    <Check className="w-2.5 h-2.5 text-zinc-950 absolute pointer-events-none opacity-0 peer-checked:opacity-100 transition-opacity stroke-[3]" />
                  </span>
                  <span className="text-xs text-zinc-300">Keep me signed in</span>
                </label>
              )}

              {mode === 'register' && (
                <>
                  <div>
                    <label className="block text-xs font-medium text-zinc-200 mb-1.5">
                      Workspace Role
                    </label>
                    <div className="grid grid-cols-2 gap-2">
                      <button
                        type="button"
                        onClick={() => setForm((prev) => ({ ...prev, role: 'ROLE_USER' }))}
                        className={`text-left rounded-lg border px-3 py-2 transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                          form.role === 'ROLE_USER'
                            ? 'border-[#14b8a6] bg-[#14b8a6]/10 text-zinc-100'
                            : 'border-zinc-800 bg-[#18181B] text-zinc-300 hover:border-zinc-700'
                        }`}
                      >
                        <div className="text-xs font-mono font-medium">ROLE_USER</div>
                        <div className="text-[11px] text-zinc-400">Query &amp; citations</div>
                      </button>
                      <button
                        type="button"
                        onClick={() => setForm((prev) => ({ ...prev, role: 'ROLE_ADMIN' }))}
                        className={`text-left rounded-lg border px-3 py-2 transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                          form.role === 'ROLE_ADMIN'
                            ? 'border-[#14b8a6] bg-[#14b8a6]/10 text-zinc-100'
                            : 'border-zinc-800 bg-[#18181B] text-zinc-300 hover:border-zinc-700'
                        }`}
                      >
                        <div className="text-xs font-mono font-medium">ROLE_ADMIN</div>
                        <div className="text-[11px] text-zinc-400">Upload &amp; delete PDFs</div>
                      </button>
                    </div>
                  </div>

                  {form.role === 'ROLE_ADMIN' && (
                    <div>
                      <label
                        htmlFor="auth-admin-secret"
                        className="block text-xs font-medium text-zinc-200 mb-1.5"
                      >
                        Admin Secret <span className="text-zinc-400 font-normal">(optional)</span>
                      </label>
                      <input
                        id="auth-admin-secret"
                        type="password"
                        value={form.adminSecret}
                        onChange={handleChange('adminSecret')}
                        placeholder="Leave blank if not enforced"
                        className={`${inputBase} ${inputNormal} px-3 py-2`}
                      />
                    </div>
                  )}
                </>
              )}

              {errorMessage && (
                <p className="text-xs text-red-400 pt-0.5" role="alert">
                  {errorMessage}
                </p>
              )}

              <button
                type="submit"
                disabled={submitting}
                className="w-full rounded-lg bg-[#14b8a6] text-zinc-950 hover:bg-[#2dd4bf] disabled:opacity-60 disabled:cursor-not-allowed py-2 px-4 text-sm font-semibold inline-flex items-center justify-center gap-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] focus-visible:ring-offset-2 focus-visible:ring-offset-[#121215] transition"
              >
                {submitting && <Loader2 className="w-4 h-4 animate-spin" />}
                <span>
                  {submitting
                    ? mode === 'login'
                      ? 'Signing in...'
                      : 'Creating account...'
                    : mode === 'login'
                    ? 'Sign In'
                    : 'Create Account'}
                </span>
              </button>
            </form>

            {mode === 'login' && import.meta.env.DEV && (
              <div className="mt-5 space-y-3">
                <div className="relative flex items-center">
                  <div className="flex-grow border-t border-zinc-800/80" />
                  <span className="px-3 text-[11px] uppercase tracking-wider text-zinc-400">
                    Demo accounts (development only)
                  </span>
                  <div className="flex-grow border-t border-zinc-800/80" />
                </div>

                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    type="button"
                    onClick={() => fillDemoCredentials('admin@enterprise.com', 'Admin@1234')}
                    className="border border-zinc-800 bg-zinc-900/60 hover:bg-zinc-800 text-zinc-200 text-xs py-2 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition font-medium"
                  >
                    Admin Vault
                  </button>
                  <button
                    type="button"
                    onClick={() => fillDemoCredentials('employee@enterprise.com', 'User@1234')}
                    className="border border-zinc-800 bg-zinc-900/60 hover:bg-zinc-800 text-zinc-200 text-xs py-2 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition font-medium"
                  >
                    Employee Q&amp;A
                  </button>
                </div>
              </div>
            )}
          </main>
        </div>

        {/* Minimal Footer */}
        <footer className="flex flex-wrap items-center justify-between gap-3 px-1 pt-1">
          <button
            type="button"
            onClick={() => setHealthModalOpen(true)}
            className="inline-flex items-center gap-2 text-xs text-zinc-300 hover:text-zinc-100 rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
          >
            <span className={`w-2 h-2 rounded-full ${statusDot}`} />
            <span>{statusText}</span>
          </button>

          <span className="text-xs text-zinc-400">
            Answers are generated only from your documents
          </span>
        </footer>
      </div>

      <SystemHealthModal
        open={healthModalOpen}
        onClose={() => setHealthModalOpen(false)}
        health={health}
        onRefresh={checkHealth}
      />
    </div>
  );
}
