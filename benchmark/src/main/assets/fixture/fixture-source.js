// The source of the reader benchmarks: one comic of three chapters of 200 pages and one novel of two chapters. The server
// that serves this file replaces the words wrapped in double underscores below, so every address points at the server that is running.
// Nothing here ships.
const ORIGIN = '__ORIGIN__';
const PAGES = __PAGE_COUNT__;
const COMIC = { id: 'comic', title: '__COMIC_TITLE__', chapters: ['c1', 'c2', 'c3'] };
const NOVEL = { id: 'novel', title: '__NOVEL_TITLE__', chapters: ['n1', 'n2'] };
const NOVEL_NAMES = { n1: '__NOVEL_CHAPTER_ONE__', n2: '__NOVEL_CHAPTER_TWO__' };
const LONG_AGO = 1700000000000;

function summary(entry, medium) {
  return {
    mangaId: entry.id,
    title: entry.title,
    image: ORIGIN + '/img/cover/' + entry.id + '.jpg',
    tags: ['benchmark'],
    chapters: entry.chapters.length,
    medium: medium,
  };
}

module.exports.Source = class {
  constructor() {
    this.requests = App.createRequestManager({ rateLimit: { requestsPerSecond: 50 } });
  }

  getSourceFeeds() {
    return [{ id: 'recent', name: 'Recent' }];
  }

  async getSearchResults(request, metadata) {
    const wanted = request.title ? request.title.toLowerCase() : '';
    const all = [summary(COMIC, 'comic'), summary(NOVEL, 'novel')];
    return { results: all.filter((item) => item.title.toLowerCase().includes(wanted)) };
  }

  async getMangaDetails(mangaId) {
    const novel = mangaId === NOVEL.id;
    const info = summary(novel ? NOVEL : COMIC, novel ? 'novel' : 'comic');
    info.summary = 'Generated pages and text for the reader benchmarks.';
    info.author = 'Benchmark';
    info.completed = true;
    return { mangaInfo: info };
  }

  async getChapters(mangaId) {
    if (mangaId === NOVEL.id) {
      return NOVEL.chapters.map((id, index) => ({ id: id, name: NOVEL_NAMES[id], number: index + 1, time: LONG_AGO + index }));
    }
    return COMIC.chapters.map((id, index) => ({ id: id, name: 'Issue ' + (index + 1), number: index + 1, time: LONG_AGO + index }));
  }

  async getChapterDetails(mangaId, chapterId) {
    if (mangaId === NOVEL.id) {
      const response = await this.requests.schedule({ url: ORIGIN + '/text/novel/' + chapterId + '.txt' });
      if (response.status !== 200) throw new Error('The fixture text answered HTTP ' + response.status);
      return { pages: [], text: response.data };
    }
    const pages = [];
    for (let index = 0; index < PAGES; index++) pages.push(ORIGIN + '/img/comic/' + chapterId + '/' + index + '.jpg');
    return { pages: pages };
  }
};
