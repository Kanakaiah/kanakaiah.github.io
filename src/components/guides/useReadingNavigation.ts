import { useLocation, useNavigate } from 'react-router-dom';
import { readerPath } from '../../utils/readerRoute';

interface ReadingLocation {
  returnTo?: string;
  popOnReturn?: boolean;
  fromReview?: boolean;
  readerVersion?: string;
}

/** Only pop a history entry we explicitly created. Pasted links get a safe local fallback. */
export function useReadingNavigation() {
  const navigate = useNavigate();
  const location = useLocation();
  const route = location.state as ReadingLocation | null;
  const origin = { returnTo: location.pathname + location.search, popOnReturn: true };

  function back(fallback: string) {
    if (route?.popOnReturn && window.history.state?.idx > 0) {
      navigate(-1);
      return;
    }
    const path = route?.returnTo;
    navigate(path?.startsWith('/') && !path.startsWith('//') ? path : fallback, { replace: true });
  }

  function openReading(bookId: string, chapter: number, verse?: number, readerVersion?: string) {
    const path = readerPath(bookId, chapter, verse);
    if (path) navigate(path, { state: { ...origin, readerVersion } });
  }

  return { route, origin, back, openReading };
}
