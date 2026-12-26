import { useState } from "react";
import {
  AlertTriangle,
  Eye,
  EyeOff,
  KeyRound,
  Loader2,
  LogIn,
  RefreshCw,
  ShieldCheck,
  UserPlus,
  WifiOff,
} from "lucide-react";
import { ApiError, NetworkError, errText, useStore } from "../lib/store";
import { useT, formatNumber } from "../i18n";
import { Logo } from "../components/Logo";
import { LanguageToggle } from "../components/LanguageToggle";

const USERNAME_RE = /^[A-Za-z0-9._-]{3,24}$/;

/**
 * Siow Client Edition entry screen.
 *
 * The server endpoint is resolved internally by the store and is never shown,
 * entered or configured here. This screen only reflects the automatic
 * connection state and offers sign-in / invitation registration once the
 * server answers.
 */
export function ClientConnectPage() {
  const lang = useStore((s) => s.settings.language);
  const t = useT(lang);
  const appInfo = useStore((s) => s.appInfo);
  const lastClient = useStore((s) => s.settings.lastClient);
  const clientConnect = useStore((s) => s.clientConnect);
  const retryClientConnect = useStore((s) => s.retryClientConnect);
  const clientLoginCurrent = useStore((s) => s.clientLoginCurrent);
  const clientRegisterCurrent = useStore((s) => s.clientRegisterCurrent);

  const [tab, setTab] = useState<"login" | "register">("login");
  const [username, setUsername] = useState(lastClient?.userName ?? "");
  const [password, setPassword] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [invite, setInvite] = useState("");
  const [showPass, setShowPass] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const formatServerError = (e: unknown): string => {
    if (e instanceof NetworkError) return t("connect.errConnection");
    if (e instanceof ApiError) {
      const m = e.message.toLowerCase();
      if (e.status === 429 || m.includes("too many")) return t("connect.errRate");
      if (e.status === 401) return t("connect.errLogin");
      if (m.includes("invitation") || m.includes("invite")) return t("connect.errInvite");
      if (m.includes("full")) return t("connect.errFull");
      if (m.includes("username is already taken")) return t("connect.errTaken");
      if (m.includes("password")) return t("connect.errPasswordShort");
      if (m.includes("username")) return t("connect.errUsername");
      if (m.includes("display name")) return t("connect.errDisplay");
      return m.includes("connection") ? t("connect.errConnection") : t("common.error");
    }
    return errText(e);
  };

  const submitLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (!username.trim() || !password) return setError(t("connect.errFields"));
    setBusy(true);
    try {
      await clientLoginCurrent(username.trim(), password);
    } catch (err) {
      setError(formatServerError(err));
      if (err instanceof NetworkError) retryClientConnect();
    } finally {
      setBusy(false);
    }
  };

  const submitRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const code = invite.trim().toUpperCase();
    if (!code || !username.trim() || !displayName.trim() || !password) return setError(t("connect.errFields"));
    if (code.length !== 8) return setError(t("connect.errInvite"));
    if (!USERNAME_RE.test(username.trim())) return setError(t("connect.errUsername"));
    if (displayName.trim().length > 32) return setError(t("connect.errDisplay"));
    if (password.length < 8) return setError(t("connect.errPasswordShort"));
    setBusy(true);
    try {
      await clientRegisterCurrent(code, username.trim(), displayName.trim(), password);
    } catch (err) {
      setError(formatServerError(err));
      if (err instanceof NetworkError) retryClientConnect();
    } finally {
      setBusy(false);
    }
  };

  const status = clientConnect.status;
  const health = clientConnect.health;
  const serverFull = Boolean(health && health.users >= health.max_users);
  const hasSavedSession = useStore((s) => s.settings.session?.mode === "client");

  return (
    <div className="auth-screen">
      <div className="auth-topbar">
        <LanguageToggle />
      </div>

      <div className="client-auth-inner">
        <header className="client-auth-head">
          <Logo size={56} />
          <h1 className="welcome-title">{t("connect.clientTitle")}</h1>
          <p className="client-auth-sub">{t("connect.clientSubtitle")}</p>
        </header>

        {status === "connecting" && (
          <section className="card client-conn-card" role="status" aria-live="polite">
            <div className="client-conn-icon is-loading">
              <Loader2 size={24} className="spin" />
            </div>
            <div className="client-conn-title">
              {clientConnect.attempt > 0 || hasSavedSession ? t("connect.reconnectingTitle") : t("connect.connectingTitle")}
            </div>
            <div className="client-conn-text">{t("connect.connectingBody")}</div>
          </section>
        )}

        {status === "unreachable" && (
          <section className="card client-conn-card is-error" role="alert">
            <div className="client-conn-icon is-error">
              <WifiOff size={24} />
            </div>
            <div className="client-conn-title">{t("connect.unreachableTitle")}</div>
            <div className="client-conn-text">{t("connect.unreachableBody")}</div>
            <button type="button" className="btn btn-secondary" onClick={retryClientConnect}>
              <RefreshCw size={16} />
              {t("common.retry")}
            </button>
          </section>
        )}

        {status === "ready" && (
          <>
            <div className="client-server-chip" role="status">
              <span className="client-server-dot" aria-hidden="true" />
              <span>
                {health ? t("connect.connectedTo", { name: health.name }) : t("common.connected")}
              </span>
              {health && (
                <span className="client-server-count">
                  {formatNumber(health.users, lang)}/{formatNumber(health.max_users, lang)}
                </span>
              )}
            </div>

            <section className="card connect-auth-card">
              <div className="tabs" role="tablist">
                <button
                  type="button"
                  role="tab"
                  aria-selected={tab === "login"}
                  className={`tab ${tab === "login" ? "active" : ""}`}
                  onClick={() => {
                    setTab("login");
                    setError(null);
                  }}
                >
                  <LogIn size={16} />
                  {t("connect.tabLogin")}
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={tab === "register"}
                  className={`tab ${tab === "register" ? "active" : ""}`}
                  onClick={() => {
                    setTab("register");
                    setError(null);
                  }}
                >
                  <UserPlus size={16} />
                  {t("connect.tabRegister")}
                </button>
              </div>

              {tab === "login" ? (
                <form className="auth-form" onSubmit={submitLogin} noValidate>
                  <label className="field">
                    <span>{t("connect.username")}</span>
                    <input
                      className="input ltr"
                      value={username}
                      onChange={(e) => setUsername(e.target.value)}
                      autoComplete="username"
                      spellCheck={false}
                      autoCapitalize="none"
                    />
                  </label>
                  <label className="field">
                    <span>{t("connect.password")}</span>
                    <div className="input-with-btn">
                      <input
                        className="input ltr"
                        type={showPass ? "text" : "password"}
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        autoComplete="current-password"
                      />
                      <button
                        type="button"
                        className="icon-btn"
                        onClick={() => setShowPass((v) => !v)}
                        aria-label={showPass ? t("common.hidePassword") : t("common.showPassword")}
                      >
                        {showPass ? <EyeOff size={17} /> : <Eye size={17} />}
                      </button>
                    </div>
                  </label>
                  {error && (
                    <div className="form-error" role="alert">
                      <AlertTriangle size={16} />
                      <span>{error}</span>
                    </div>
                  )}
                  <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
                    {busy ? <Loader2 size={18} className="spin" /> : <LogIn size={18} />}
                    {busy ? t("connect.working") : t("connect.login")}
                  </button>
                  <div className="saved-client-meta">
                    <ShieldCheck size={13} />
                    <span>{t("connect.savedHint")}</span>
                  </div>
                </form>
              ) : (
                <form className="auth-form" onSubmit={submitRegister} noValidate>
                  {serverFull && (
                    <div className="notice notice-warn">
                      <AlertTriangle size={16} />
                      <span>{t("connect.errFull")}</span>
                    </div>
                  )}
                  <label className="field">
                    <span>{t("connect.invite")}</span>
                    <div className="input-icon-wrap">
                      <KeyRound size={17} />
                      <input
                        className="input ltr has-icon code-input"
                        dir="ltr"
                        value={invite}
                        onChange={(e) => setInvite(e.target.value.toUpperCase().replace(/\s+/g, ""))}
                        placeholder={t("connect.invitePlaceholder")}
                        maxLength={8}
                        spellCheck={false}
                        autoCapitalize="characters"
                        autoComplete="off"
                      />
                    </div>
                  </label>
                  <div className="form-grid two">
                    <label className="field">
                      <span>{t("connect.displayName")}</span>
                      <input
                        className="input"
                        value={displayName}
                        onChange={(e) => setDisplayName(e.target.value)}
                        maxLength={32}
                        autoComplete="name"
                      />
                    </label>
                    <label className="field">
                      <span>{t("connect.username")}</span>
                      <input
                        className="input ltr"
                        value={username}
                        onChange={(e) => setUsername(e.target.value)}
                        maxLength={24}
                        autoComplete="username"
                        spellCheck={false}
                        autoCapitalize="none"
                      />
                    </label>
                  </div>
                  <label className="field">
                    <span>{t("connect.password")}</span>
                    <div className="input-with-btn">
                      <input
                        className="input ltr"
                        type={showPass ? "text" : "password"}
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        autoComplete="new-password"
                        maxLength={200}
                      />
                      <button
                        type="button"
                        className="icon-btn"
                        onClick={() => setShowPass((v) => !v)}
                        aria-label={showPass ? t("common.hidePassword") : t("common.showPassword")}
                      >
                        {showPass ? <EyeOff size={17} /> : <Eye size={17} />}
                      </button>
                    </div>
                    <small className="field-hint">{t("connect.passwordHint")}</small>
                  </label>
                  {error && (
                    <div className="form-error" role="alert">
                      <AlertTriangle size={16} />
                      <span>{error}</span>
                    </div>
                  )}
                  <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
                    {busy ? <Loader2 size={18} className="spin" /> : <UserPlus size={18} />}
                    {busy ? t("connect.working") : t("connect.register")}
                  </button>
                </form>
              )}
            </section>
          </>
        )}

        <footer className="auth-footer">
          <span>Siow {appInfo?.version ? `v${appInfo.version}` : ""}</span>
        </footer>
      </div>
    </div>
  );
}
