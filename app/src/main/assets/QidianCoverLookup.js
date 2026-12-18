(() => {
      const text = el => el?.textContent?.trim() || '';
      const rows = [];
      for (const a of document.querySelectorAll('a[data-bid]')) {
        const title = text(a.querySelector('h2'));
        const author = text(a.querySelector('p[class*="BookAuthor"]') || a.querySelectorAll('p')[1]);
        if (title && author) rows.push({id:a.dataset.bid,title,author});
      }
      return JSON.stringify(rows);
    })()
