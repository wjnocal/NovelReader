(() => {
  // Only the book list on a public full ranking page, never recommendation sidebars.
  const text = e => (e?.innerText || '').replace(/\s+/g,' ').trim();
  const route = location.pathname.match(/^\/rank\/([a-zA-Z]+)\//);
  if (!route || !['www.qidian.com','www.qdmm.com'].includes(location.hostname)) return '';
  const root = route[0], slug = route[1];
  const books = [];
  for (const item of document.querySelectorAll('li[data-rid]')) {
    const info = item.querySelector('.book-mid-info');
    const link = info?.querySelector('h2 a[data-bid]');
    if (!link) continue;
    const id = link.dataset.bid, title = text(link);
    const rank = Number(text(item.querySelector('.rank-tag')));
    const author = text(info.querySelector('.author .name'));
    if (!/^\d{1,16}$/.test(id) || !title || !author || !Number.isInteger(rank) || rank < 1) return '';
    const category = text(info.querySelector('.author a:not(.name)'));
    const intro = text(info.querySelector('.intro')).slice(0,1200);
    const status = text(info.querySelector('.author span'));
    const total = text(item.querySelector('.book-right-info .total'));
    // Never display unrecognizable glyphs or infer a vote count from another column.
    const votes = /^[\d,.]+(?:万|亿)?\s*[\u4e00-\u9fff]{1,8}$/.test(total) ? total : '';
    const words = [status, text(info.querySelector('.update span')).slice(0,10)].filter(Boolean).join(' · ');
    books.push({id,rank,title,author,category,intro,votes,words});
  }
  if (!books.length || document.readyState === 'loading') return '';
  const categories = [], periods = [];
  for (const a of document.querySelectorAll('a[data-filter-key],a[data-chanid],a[href*="/rank/"]')) {
    const name = text(a);
    if (!name || name.length > 12) continue;
    const path = a.pathname || '';
    const same = path.startsWith(root);
    const key = a.dataset.filterKey;
    const category = key === 'chanId' ? a.dataset.filterValue :
        a.dataset.chanid || (same && path.match(/\/chn(\d+)\//)?.[1]);
    const date = key === 'dateType' ? a.dataset.filterValue :
        same && path.match(/\/datetype([123])\//)?.[1];
    if (category && /^\d{1,6}$/.test(category) && !categories.some(x=>x.value===category))
      categories.push({name,value:category});
    if (date && /^[123]$/.test(date) && /^(日榜|周榜|月榜|总榜)$/.test(name) && !periods.some(x=>x.value===date))
      periods.push({name,value:date});
  }
  // The selected period is sometimes rendered as plain text instead of a link.
  if (slug === 'recom' || slug === 'newfans') {
    periods.splice(0, periods.length, {name:'周榜',value:'1'}, {name:'月榜',value:'2'});
    if (slug === 'recom') periods.push({name:'总榜',value:'3'});
  }
  const next = document.querySelector('a.lbf-pagination-next[href]');
  const nextPath = next && next.hostname===location.hostname && next.pathname.startsWith(root)
      && /page\d+\/$/.test(next.pathname) && !next.classList.contains('lbf-pagination-disabled')
      ? next.pathname : '';
  return JSON.stringify({books,categories,periods,nextPath});
})()
