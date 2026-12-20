import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowRight, BookOpen, BookmarkPlus, ChartNoAxesCombined, Search, Settings, SlidersHorizontal } from 'lucide-react';
import { useApp } from '../context/AppContext';
import { getBookName } from '../utils/localization';
import { isDue } from '../utils/sm2';
import { useNow } from '../utils/useNow';
import { OT_BOOKS } from '../data/otBooks';
import { NT_BOOKS } from '../data/ntBooks';
import { loadReaderPosition } from '../utils/readerPosition';
import { readerPath } from '../utils/readerRoute';
import { editionLabel, passageCount, savedCollections } from '../components/dashboard/passages';
import { loadPausedReview } from '../components/practice/pausedReview';

const books = [...OT_BOOKS, ...NT_BOOKS];

function ReadingCard() {
  const { state } = useApp();
  const navigate = useNavigate();
  const pos = loadReaderPosition();
  const saved = books.find(book => book.id === pos.bookId);
  const book = saved ?? books[0];
  const chapter = saved ? pos.chapter : 1;
  const version = state.settings.bibleVersion || 'LSB';
  const verse = saved && pos.hasOpened ? pos.verse : undefined;
  const [image, setImage] = useState<'png' | 'jpg' | null>('png');
  return (
    <section className="reading-card">
      <h2>{pos.hasOpened && saved ? 'Continue reading' : 'Read Scripture'}</h2>
      <button onClick={() => navigate(readerPath(book.id, chapter, verse) ?? '/guides', {
        state: { returnTo: '/', popOnReturn: true },
      })}>
        {image
          ? <img alt="" src={'/chapters/' + book.id + '/ch' + chapter + '.' + image}
              onError={() => setImage(image === 'png' ? 'jpg' : null)} />
          : <span className="reading-fallback"><BookOpen aria-hidden="true" size={44} /></span>}
        <span className="reading-caption">
          <span>{getBookName(book.id, book.name, version)} {chapter}{verse ? ':' + verse : ''}
            <small>{editionLabel(version)}</small>
          </span>
          <ArrowRight aria-hidden="true" />
        </span>
      </button>
    </section>
  );
}

function openSettings(backup = false) {
  window.dispatchEvent(new CustomEvent('remora:open-settings', { detail: backup ? 'backup' : 'main' }));
}

export function Dashboard() {
  const { state } = useApp();
  const navigate = useNavigate();
  const now = useNow();
  const [topic, setTopic] = useState('');
  const [order, setOrder] = useState('weakest');
  const [options, setOptions] = useState(false);
  const collections = savedCollections(state.topics || [], state.verses);
  const chosen = collections.find(c => c.id === topic);
  const due = (chosen?.verses ?? state.verses).filter(v => isDue(v.sm2)).length;
  const paused = loadPausedReview(state.verses);
  const empty = !state.verses.length;
  const save = () => navigate('/?add=true', { replace: true });
  const review = (all = false) => {
    const query = new URLSearchParams({ mode: due ? 'review' : 'free', order });
    if (chosen) query.set('topic', chosen.id);
    if (all) query.set('limit', 'all');
    navigate('/practice?' + query, { state: { returnTo: '/' } });
  };

  return (
    <div className="today-page">
      <header>
        <div>
          <h1 className="destination-title">Today</h1>
          <p>{now.toLocaleDateString(undefined, { weekday: 'long', month: 'long', day: 'numeric' })}</p>
        </div>
        <button aria-label="Search Scripture" onClick={() => navigate('/lookup', { state: { returnTo: '/', popOnReturn: true } })}><Search /></button>
        <button aria-label="Settings" onClick={() => openSettings()}><Settings /></button>
      </header>
      <div className="today-cards">
        <section className="review-panel" aria-labelledby="review-heading">
          <div className="review-title">
            <h2 id="review-heading">{paused ? 'Pick up your review' : empty ? 'Where would you like to start?'
              : !due ? 'All caught up' : passageCount(due) + ' ready'}</h2>
            {!paused && !empty && <button aria-label={options ? 'Hide review options' : 'Review options'}
              aria-expanded={options} onClick={() => setOptions(!options)}><SlidersHorizontal /></button>}
          </div>
          <p>{paused ? 'Continue at passage ' + (paused.index + 1) + ' of ' + paused.ids.length + '.'
            : empty ? 'Read a chapter or save a passage to practice.'
            : !due ? 'No passages due in ' + (chosen?.name ?? 'All saved') + '. Practice whenever you like.'
            : chosen?.name || (due > 5 ? 'Start with five, or review them all.' : 'Recall the words before looking.')}</p>
          <div className="review-actions">
            <button className="start-review" onClick={() => {
              if (paused) navigate('/practice?mode=resume');
              else if (empty) navigate('/guides/genesis', { state: { returnTo: '/', popOnReturn: true } });
              else review();
            }}>
              {paused ? 'Resume review' : empty ? 'Choose a passage' : due ? 'Review ' + Math.min(5, due) : 'Practice passages'}
              <ArrowRight size={20} aria-hidden="true" />
            </button>
            {!paused && due > 5 && <button onClick={() => review(true)}>All {due}</button>}
            {empty && <>
              <button onClick={save}>Save a passage</button>
              <button onClick={() => openSettings(true)}>Restore a backup</button>
            </>}
          </div>
          {options && !paused && !empty && <>
            <label>Collection
              <select value={chosen?.id ?? ''} onChange={e => setTopic(e.target.value)}>
                <option value="">All saved</option>
                {collections.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
              </select>
            </label>
            <label>Order
              <select value={order} onChange={e => setOrder(e.target.value)}>
                <option value="weakest">Weakest</option>
                <option value="due-date">Due date</option>
                <option value="canonical">Canonical</option>
                <option value="random">Random</option>
              </select>
            </label>
          </>}
        </section>
        <ReadingCard />
      </div>
      <div className="today-shortcuts">
        {!empty && <button onClick={save}><BookmarkPlus aria-hidden="true" />Save a passage<ArrowRight aria-hidden="true" /></button>}
        <button onClick={() => navigate('/retention', { state: { returnTo: '/' } })}>
          <ChartNoAxesCombined aria-hidden="true" />Your progress
          {state.streak > 0 && <small>{state.streak}-day streak</small>}
          <ArrowRight aria-hidden="true" />
        </button>
      </div>
    </div>
  );
}
