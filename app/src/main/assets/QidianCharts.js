(() => {
      const text = el => el?.textContent?.replace(/\s+/g,' ').trim() || '';
      const rows = [];
      if (location.pathname.startsWith('/strongrec')) {
        for (const a of document.querySelectorAll('a.bookItem[data-bid]')) {
          const title = text(a.querySelector('h2'));
          const id = a.dataset.bid;
          const [intro,author] = [...a.querySelectorAll('p')].map(text);
          if (!title || !id || !author) continue;
          const category = text(a.querySelector('a[href*="/category/"]'));
          const words = [...a.querySelectorAll('em')].map(text).find(x=>x.endsWith('字')) || '';
          rows.push({id,rank:rows.length+1,title,author,category,words,votes:'',intro});
        }
        return JSON.stringify(rows);
      }
      for (const item of document.querySelectorAll('.y-list__item')) {
        const a = item.querySelector('a[href*="/book/"]');
        const id = a?.getAttribute('href')?.match(/\/book\/(\d+)/)?.[1];
        const h = a?.querySelector('h2');
        const title = text(h);
        const rank = Number(h?.getAttribute('title')?.match(/第(\d+)位/)?.[1] || text(h?.previousElementSibling));
        if (!id || !title || !rank) continue;
        const parts = [...a.querySelectorAll('p')];
        const [author='', category='', words=''] = text(parts.at(-1)).split(/\s*·\s*/);
        const votes = text(h?.nextElementSibling).match(/[\d,.]+(?:万|亿)?月票/)?.[0] || '';
        rows.push({id,rank,title,author,category,words,votes,intro:parts.length>1?text(parts[0]).slice(0,1200):''});
      }
      return JSON.stringify(rows);
    })()
