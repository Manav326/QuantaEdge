'use client';


import { apiFetch } from './apiClient';
import { UiText } from '../i18n/useUiTranslation';
import { useEffect, useState } from 'react';
import { LanguageSwitcher, LocaleText } from './LanguageProvider';
import QuantaEdgeBrand from './QuantaEdgeBrand';
import { useTenantBranding } from './TenantBrandingProvider';
import { usePathname, useRouter } from 'next/navigation';

type Session = { role?: string; workspace?: string; staffId?: number; studentId?: number; userId?: number; permissions?: string[] };
type WorkspaceRole = 'student' | 'parent';
let fetchRecoveryInstalled = false;
let verifiedWorkspace: WorkspaceRole | null = null;
const AUTH_REQUEST_TIMEOUT_MS = 8_000;
const SESSION_CHECK_TIMEOUT_MS = 10_000;

function boundedFetch(fetcher: typeof window.fetch, input: RequestInfo | URL, init?: RequestInit, timeoutMs = AUTH_REQUEST_TIMEOUT_MS) {
  const inheritedSignal = init?.signal ?? (input instanceof Request ? input.signal : undefined);
  const controller = new AbortController();
  const relayAbort = () => controller.abort(inheritedSignal?.reason);
  if (inheritedSignal?.aborted) controller.abort(inheritedSignal.reason);
  else inheritedSignal?.addEventListener('abort', relayAbort, { once: true });
  const timer = window.setTimeout(() => controller.abort(new DOMException('Request timed out.', 'TimeoutError')), timeoutMs);
  return fetcher(input, { ...init, signal: controller.signal }).finally(() => {
    window.clearTimeout(timer);
    inheritedSignal?.removeEventListener('abort', relayAbort);
  });
}

function withSessionTimeout<T>(operation: Promise<T>): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const timer = window.setTimeout(() => reject(new Error('Session verification timed out. Please retry.')), SESSION_CHECK_TIMEOUT_MS);
    operation.then(
      value => { window.clearTimeout(timer); resolve(value); },
      error => { window.clearTimeout(timer); reject(error); },
    );
  });
}

function navigateWithFallback(router: ReturnType<typeof useRouter>, href: string) {
  const sourcePath = window.location.pathname;
  router.replace(href);
  window.setTimeout(() => {
    if (window.location.pathname === sourcePath) window.location.replace(href);
  }, 1_500);
}

function normalizedInstitutionCode(raw: string | null | undefined): string | null {
  const code = String(raw ?? '').trim().toUpperCase();
  return /^[A-Z0-9][A-Z0-9_-]{2,31}$/.test(code) ? code : null;
}

/**
 * Sends a tenant selector from the school entry route or route-scoped identity handoff.
 * This client-side value is never an authorization decision; the API validates it against
 * the authenticated member and the requested course/offer on each tenant-scoped operation.
 */
function institutionCodeForRequest(): string | null {
  const path = window.location.pathname;
  // Institution-admin and HRMS scope comes from their own authenticated session/control plane.
  if (path.startsWith('/institution') || path.startsWith('/hrms') || path.startsWith('/admin')) return null;

  const segments = path.split('/').filter(Boolean);
  if (segments.length >= 2 && segments[0].toLowerCase() === 'school') {
    const routeCode = normalizedInstitutionCode(segments[1]);
    if (routeCode) return routeCode;
  }
  const query = new URLSearchParams(window.location.search);
  const queryCode = normalizedInstitutionCode(
    query.get('institution') || query.get('institutionCode') || query.get('institution_code') || query.get('tenant')
  );
  if (queryCode) return queryCode;

  const routeCookies = [
    { path: '/login/student', name: 'qe-tenant-login-student' },
    { path: '/parent/learning', name: 'qe-tenant-parent' },
    { path: '/parent', name: 'qe-tenant-parent' },
    { path: '/student', name: 'qe-tenant-student' },
    { path: '/signup', name: 'qe-tenant-signup' },
    { path: '/session', name: 'qe-tenant-session' },
  ];
  const matchingCookie = routeCookies.find(cookie => path === cookie.path || path.startsWith(cookie.path + '/'));
  if (matchingCookie) {
    const raw = document.cookie.split(';').map(part => part.trim())
      .find(part => part.startsWith(matchingCookie.name + '='))
      ?.slice(matchingCookie.name.length + 1);
    if (raw) {
      try {
        const cookieCode = normalizedInstitutionCode(decodeURIComponent(raw));
        if (cookieCode) return cookieCode;
      } catch { /* Invalid tenant metadata is ignored and cannot authenticate a request. */ }
    }
  }
  if (path.startsWith('/student') || path.startsWith('/parent') || path.startsWith('/session')) {
    try {
      const stored = normalizedInstitutionCode(window.sessionStorage.getItem('qe.institution.brand-code.v1'));
      if (stored) return stored;
    } catch { /* The QuantaEdge entry point below remains available when storage is blocked. */ }
  }

  // The platform's own public URL is the QuantaEdge institution, not a global-user area.
  // Tenant-branded routes/cookies above take precedence. Unknown custom domains fail closed
  // rather than being silently assigned to QuantaEdge.
  const hostname = window.location.hostname.toLowerCase();
  const quantaEdgePlatformHosts = new Set(['qe.thinkwithsujeet.in', 'localhost', '127.0.0.1']);
  if (quantaEdgePlatformHosts.has(hostname)) return 'QUANTA-EDGE';
  return null;
}

function workspaceRequest(input: RequestInfo | URL, init?: RequestInit): Request {
  const headers = new Headers(input instanceof Request ? input.headers : undefined);
  new Headers(init?.headers).forEach((value, key) => headers.set(key, value));
  const explicitWorkspace = headers.get('X-QE-Workspace');
  const path = window.location.pathname;
  const inferredWorkspace = path.startsWith('/institution')
    ? 'INSTITUTION'
    : path.startsWith('/admin') ? 'EDUCATION_ADMIN'
    : path.startsWith('/hrms') ? 'HRMS'
    : path === '/parent/learning' || path.startsWith('/parent/learning/') ? 'STUDENT'
    : path.startsWith('/student') || path === '/login/student' || path === '/signup' ? 'STUDENT'
    : path.startsWith('/parent') || path === '/login/parent' ? 'PARENT'
    : explicitWorkspace || 'LEARNING';
  headers.set('X-QE-Workspace', explicitWorkspace || inferredWorkspace);
  const institutionCode = institutionCodeForRequest();
  if (institutionCode) headers.set('X-QE-Institution-Code', institutionCode);
  return new Request(input instanceof Request ? input.clone() : input, { ...init, headers });
}

function installRefreshRecovery() {
  if (fetchRecoveryInstalled || typeof window === 'undefined') return () => {};
  fetchRecoveryInstalled = true;
  const nativeFetch = window.fetch.bind(window);
  let refreshInFlight: Promise<boolean> | null = null;
  const excluded = ['/api/v1/auth/refresh', '/api/v1/auth/logout', '/api/v1/auth/account-signup/request-otp', '/api/v1/auth/account-signup/verify-otp', '/api/v1/auth/request-otp', '/api/v1/auth/verify-otp', '/api/v1/auth/parent-login', '/api/v1/auth/student-login', '/api/v1/auth/preview-login', '/api/v1/institution/auth/login', '/api/v1/institution/auth/refresh', '/api/v1/institution/auth/logout', '/api/v1/institution/auth/change-password'];
  const enhancedFetch: typeof window.fetch = async (input, init) => {
    let target: URL | null = null;
    try {
      const raw = input instanceof Request ? input.url : input instanceof URL ? input.toString() : String(input);
      target = new URL(raw, window.location.origin);
    } catch { return nativeFetch(input, init); }
    const isApi = target.origin === window.location.origin && target.pathname.startsWith('/api/v1/');
    const skip = !isApi || excluded.some(path => target!.pathname.startsWith(path));
    // Attach the portal identity to every API request, including login, refresh,
    // and logout. Ports do not isolate browser cookies on localhost.
    const requestInput = isApi ? workspaceRequest(input, init) : input;
    const requestInit = isApi ? undefined : init;
    const retryInput = requestInput instanceof Request ? requestInput.clone() : requestInput;
    const response = isApi && target.pathname.startsWith('/api/v1/auth/')
      ? await boundedFetch(nativeFetch, requestInput, requestInit)
      : await nativeFetch(requestInput, requestInit);
    if (skip || response.status !== 401) return response;
    if (!refreshInFlight) {
      const institutionPortal = window.location.pathname.startsWith('/institution');
      const refreshPath = institutionPortal ? '/api/v1/institution/auth/refresh' : '/api/v1/auth/refresh';
      refreshInFlight = boundedFetch(nativeFetch, workspaceRequest(refreshPath, { method: 'POST', cache: 'no-store' }))
        .then(result => result.ok).catch(() => false).finally(() => { refreshInFlight = null; });
    }
    const refreshed = await refreshInFlight;
    if (!refreshed) {
      // Another tab may already have rotated the shared refresh cookie.
      const crossTabRetry = await boundedFetch(nativeFetch, retryInput);
      if (crossTabRetry.ok) return crossTabRetry;
      if (crossTabRetry.status === 401) window.dispatchEvent(new Event('qe:session-expired'));
      return crossTabRetry;
    }
    const retriedResponse = await boundedFetch(nativeFetch, retryInput);
    if (retriedResponse.status === 401) window.dispatchEvent(new Event('qe:session-expired'));
    return retriedResponse;
  };
  window.fetch = enhancedFetch;
  return () => {
    if (window.fetch === enhancedFetch) window.fetch = nativeFetch;
    fetchRecoveryInstalled = false;
  };
}

function roleHome(session: Session): string | null {
  const hasStudentIdentity = Number(session.studentId) > 0
    && !(Number(session.userId) > 0)
    && !(Number(session.staffId) > 0);
  const hasParentIdentity = Number(session.userId) > 0
    && !(Number(session.studentId) > 0)
    && !(Number(session.staffId) > 0);

  // Require matching role, identity shape, and requested workspace. Never infer
  // a learner's workspace from a generic "authenticated" flag or another ID.
  if (session.role === 'STUDENT' && session.workspace === 'STUDENT' && hasStudentIdentity) return '/student';
  if (session.role === 'PARENT' && session.workspace === 'PARENT' && hasParentIdentity) return '/parent';
  return null;
}
function workspaceRole(home: string | null): WorkspaceRole | null {
  if (home?.startsWith('/student')) return 'student';
  if (home?.startsWith('/parent')) return 'parent';
  return null;
}

function hasParentPersonalLearningMode(): boolean {
  return typeof document !== 'undefined'
    && document.cookie.split(';').some(part => part.trim() === 'QE_PARENT_PERSONAL_LEARNING=1');
}
if (typeof window !== 'undefined') installRefreshRecovery();

export default function SessionBoundary({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const { brand, institutionContextRequested } = useTenantBranding();
  const [ready, setReady] = useState(false);
  const isPublicEntry = pathname === '/' || pathname === '/login' || pathname === '/login/student';
  const parentLearningRoute = pathname === '/parent/learning' || pathname.startsWith('/parent/learning/');
  const protectedWorkspace: WorkspaceRole | null = pathname.startsWith('/student') || parentLearningRoute
    ? 'student'
    : pathname.startsWith('/parent') ? 'parent' : null;
  const isProtected = protectedWorkspace !== null;
  const requiresCheck = isPublicEntry || isProtected;

  useEffect(() => installRefreshRecovery(), []);

  useEffect(() => {
    let alive = true;
    if (!requiresCheck) {
      verifiedWorkspace = null;
      setReady(true);
      return () => { alive = false; };
    }

    // A parent personal-learning session is separate from the parent account session.
    // If the learner session expires, prefer the still-valid parent workspace before
    // sending the user to a student login screen.
    const recoverParentWorkspace = async () => {
      if (!parentLearningRoute) return false;
      try {
        const parentResponse = await apiFetch('/api/v1/auth/me', {
          headers: { 'X-QE-Workspace': 'PARENT' }, cache: 'no-store',
        }, { notificationMode: 'caller' });
        if (!parentResponse.ok) return false;
        const parentSession = await parentResponse.json() as Session;
        if (roleHome(parentSession) !== '/parent') return false;
        if (alive) {
          verifiedWorkspace = 'parent';
          navigateWithFallback(router, '/parent');
        }
        return true;
      } catch {
        return false;
      }
    };

    // Validate sign-in at workspace entry. On intra-workspace navigation, reuse
    // the verified role: API routes still enforce authentication and the shared
    // refresh interceptor handles expired access sessions without blanking the UI.
    const check = async (force = false) => {
      if (isPublicEntry) verifiedWorkspace = null;
      if (parentLearningRoute && !hasParentPersonalLearningMode()) {
        verifiedWorkspace = null;
        // Never strand a parent under /student when this routing hint expires.
        // The parent route's own SessionBoundary check will verify their session.
        navigateWithFallback(router, '/parent');
        return;
      }
      if (!force && protectedWorkspace && verifiedWorkspace === protectedWorkspace) {
        setReady(true);
        return;
      }
      setReady(pathname === '/');
      try {
        const response = await withSessionTimeout((async () => {
          let current = await apiFetch('/api/v1/auth/me', { cache: 'no-store' }, { notificationMode: 'caller' });
          // On the home or Parent login entry, check Student as well so a logged-in
          // student cannot use browser Back to remain on a public login page.
          // /login/student stays Student-only: a Parent cookie must not hijack that entry.
          if (!current.ok && (pathname === '/' || pathname === '/login')) {
            const studentResponse = await apiFetch('/api/v1/auth/me', {
              headers: { 'X-QE-Workspace': 'STUDENT' }, cache: 'no-store',
            }, { notificationMode: 'caller' });
            if (studentResponse.ok) current = studentResponse;
          }
          return current;
        })());
        if (!alive) return;
        if (!response.ok) {
          if (await recoverParentWorkspace()) return;
          verifiedWorkspace = null;
          if (isProtected) navigateWithFallback(router, (pathname.startsWith('/student') || parentLearningRoute) ? '/login/student' : '/login');
          else setReady(true);
          return;
        }
        const signedIn = await response.json() as Session;
        if (!alive) return;
        const home = roleHome(signedIn);
        const homeWorkspace = workspaceRole(home);
        if (isPublicEntry && home) {
          verifiedWorkspace = homeWorkspace;
          navigateWithFallback(router, home);
          return;
        }
        const matchesHome = Boolean(home && pathname.startsWith(home))
          || Boolean(parentLearningRoute && hasParentPersonalLearningMode() && home === '/student');
        if (protectedWorkspace && home && !matchesHome) {
          verifiedWorkspace = homeWorkspace;
          navigateWithFallback(router, home);
          return;
        }
        if ((isPublicEntry || isProtected) && !home) {
          if (await recoverParentWorkspace()) return;
          verifiedWorkspace = null;
          // A staff/legacy session must not block the learning site. Let the
          // appropriate public entry render or send a protected route to login.
          if (isProtected) navigateWithFallback(router, (pathname.startsWith('/student') || parentLearningRoute) ? '/login/student' : '/login');
          else setReady(true);
          return;
        }
        verifiedWorkspace = protectedWorkspace;
        setReady(true);
      } catch {
        if (alive) {
          if (await recoverParentWorkspace()) return;
          verifiedWorkspace = null;
          if (isProtected) navigateWithFallback(router, (pathname.startsWith('/student') || parentLearningRoute) ? '/login/student' : '/login');
          else setReady(true);
        }
      }
    };
    void check();
    const onPageShow = (event: PageTransitionEvent) => {
      if (!event.persisted) return;
      document.body.classList.add('qe-session-bfcache-guard');
      verifiedWorkspace = null;
      void check(true).finally(() => document.body.classList.remove('qe-session-bfcache-guard'));
    };
    const onPopState = () => {
      verifiedWorkspace = null;
      void check(true).finally(() => document.body.classList.remove('qe-session-bfcache-guard'));
    };
    const onPageHide = () => document.body.classList.add('qe-session-bfcache-guard');
    window.addEventListener('pageshow', onPageShow);
    window.addEventListener('popstate', onPopState);
    window.addEventListener('pagehide', onPageHide);
    return () => {
      alive = false;
      window.removeEventListener('pageshow', onPageShow);
      window.removeEventListener('popstate', onPopState);
      window.removeEventListener('pagehide', onPageHide);
      document.body.classList.remove('qe-session-bfcache-guard');
    };
  }, [pathname, router, isPublicEntry, protectedWorkspace, requiresCheck, isProtected, parentLearningRoute]);


  useEffect(() => {
    if (!isProtected || !ready) return;
    let lastActivity = Date.now();
    const markActivity = () => { lastActivity = Date.now(); };
    const activityEvents = ['pointerdown', 'keydown', 'scroll', 'wheel', 'touchstart'];
    activityEvents.forEach(name => window.addEventListener(name, markActivity, { passive: true }));
    const heartbeat = window.setInterval(() => {
      if (document.visibilityState !== 'visible') return;
      if (Date.now() - lastActivity > 5 * 60 * 1000) return;
      void apiFetch('/api/v1/auth/me', { cache: 'no-store' }, { notificationMode: 'caller' }).catch(() => undefined);
    }, 2 * 60 * 1000);
    return () => {
      window.clearInterval(heartbeat);
      activityEvents.forEach(name => window.removeEventListener(name, markActivity));
    };
  }, [isProtected, ready]);

  useEffect(() => {
    const onSessionExpired = () => {
      if (isProtected) window.location.replace((pathname.startsWith('/student') || parentLearningRoute) ? '/login/student' : '/login');
    };
    window.addEventListener('qe:session-expired', onSessionExpired);
    return () => window.removeEventListener('qe:session-expired', onSessionExpired);
  }, [isProtected, pathname]);

  if (requiresCheck && pathname !== '/' && !ready) return <main className="qe-session-gate" aria-live="polite"><section><div className="qe-session-language"><LanguageSwitcher /></div><QuantaEdgeBrand href={null} variant="compact" className="qe-session-brand" /><span className="eyebrow">{brand?.displayName || (institutionContextRequested ? 'Learning space' : 'QUANTAEDGE')}</span><h1><UiText message="legacy.web.checking.your.workspace.6565b2ad" /></h1><p><UiText message="legacy.web.your.account.and.saved.session.are.bei.cbd53243" /></p></section></main>;
  return <>{children}</>;
}
