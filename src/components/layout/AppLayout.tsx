import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Outlet, NavLink, useLocation, useNavigationType, useSearchParams } from 'react-router-dom';
import { BookOpen, Bookmark, Sun, Layers } from 'lucide-react';
import { SettingsDrawer } from './SettingsDrawer';
import { AddVerseSheet } from './AddVerseSheet';

const destinations = [
  { to: '/', icon: Sun, label: 'Today' },
  { to: '/guides', icon: BookOpen, label: 'Bible' },
  { to: '/practice', icon: Layers, label: 'Practice' },
  { to: '/saved', icon: Bookmark, label: 'Saved' },
];

export function AppLayout() {
  const location = useLocation();
  const [params, setParams] = useSearchParams();
  const [settings, setSettings] = useState<'main' | 'backup' | null>(null);
  const adding = params.get('add') === 'true';
  const main = useRef<HTMLElement>(null);
  const scroll = useRef<HTMLDivElement>(null);
  const positions = useRef(new Map<string, number>());
  const action = useNavigationType();
  const { pathname, key, state } = location;
  const practicing = pathname === '/practice';
  const mode = params.get('mode');
  const inSession = practicing && (params.has('id') || (mode && mode !== 'free')
    || state?.subject === 'theme' || state?.subject === 'anchor' || state?.focusBookId);
  const reading = pathname.startsWith('/bible/') || params.has('readerBook');
  const detail = pathname.startsWith('/guides/') || params.has('guide');
  const showNav = !inSession && !reading && !detail && pathname !== '/lookup' && pathname !== '/retention';

  useEffect(() => {
    const open = (event: Event) => setSettings((event as CustomEvent).detail === 'backup' ? 'backup' : 'main');
    window.addEventListener('remora:open-settings', open);
    return () => window.removeEventListener('remora:open-settings', open);
  }, []);

  function closeAddPassage() {
    const next = new URLSearchParams(params);
    next.delete('add');
    setParams(next, { replace: true, state });
  }

  // Reader owns its verse anchor. Save each other destination separately so Back
  // can restore a long list without carrying its offset into a new screen.
  useLayoutEffect(() => {
    const node = scroll.current;
    if (!node || reading) return;
    const history = positions.current;
    const target = action === 'POP' ? history.get(key) ?? 0 : 0;
    if (action !== 'REPLACE') node.scrollTop = target;
    // The incoming route can render a loading state first. Retry on content
    // changes until the requested offset is reachable or the user takes over.
    let restoring = target > node.scrollTop + 1;
    const changes = new MutationObserver(restore);
    const resize = new ResizeObserver(restore);
    function stop() {
      restoring = false;
      changes.disconnect();
      resize.disconnect();
    }
    function restore() {
      if (!restoring || !node) return;
      if (node.firstElementChild) resize.observe(node.firstElementChild);
      node.scrollTop = target;
      if (node.scrollTop >= target - 1) stop();
    }
    if (restoring) {
      changes.observe(node, { childList: true, subtree: true });
      restore();
    }
    // Record the live offset. During cleanup the outgoing list may already be
    // gone and the browser may have clamped scrollTop back to zero.
    const remember = () => {
      if (!restoring) history.set(key, node.scrollTop);
    };
    node.addEventListener('scroll', remember, { passive: true });
    const interactions = ['wheel', 'touchstart', 'keydown', 'pointerdown'];
    interactions.forEach(event => node.addEventListener(event, stop, { passive: true }));
    return () => {
      stop();
      node.removeEventListener('scroll', remember);
      interactions.forEach(event => node.removeEventListener(event, stop));
      if (history.size > 80) history.delete(history.keys().next().value!);
    };
  }, [action, key, reading]);

  return (
    <div className="remora-shell">
      <button className="skip-to-content" onClick={() => main.current?.focus()}>Skip to main content</button>
      {showNav && (
        <nav className="app-destinations" aria-label="Main navigation">
          {destinations.map(({ to, icon: Icon, label }) => (
            <NavLink key={to} to={to} end={to === '/'}>
              <span><Icon aria-hidden="true" size={24} strokeWidth={1.85} /></span>
              {label}
            </NavLink>
          ))}
        </nav>
      )}
      <main id="main-content" ref={main} tabIndex={-1} className="flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden relative focus:outline-none">
        <div id="main-scroll-container" ref={scroll}
          className={`min-h-0 flex-1 overflow-y-auto w-full ${practicing || reading ? '' : 'px-4 sm:px-6 lg:px-8'}`}
          style={{
            paddingTop: reading || detail ? 0 : 'env(safe-area-inset-top, 0px)',
            paddingBottom: reading ? 0 : showNav ? '0px' : 'env(safe-area-inset-bottom, 0px)',
          }}>
          <Outlet />
        </div>
      </main>
      {settings && <SettingsDrawer isOpen showBackup={settings === 'backup'} onClose={() => setSettings(null)} />}
      <AddVerseSheet isOpen={adding} onClose={closeAddPassage} />
    </div>
  );
}
