/**
 * 正方教务（新版 / jwglxt）课程表解析脚本。
 *
 * 运行环境：由 Android 内置浏览器在教务页面上下文（主世界）中注入执行，
 * 也可以作为普通脚本被单测环境加载。
 *
 * 解析策略：
 *   1. 优先调用正方新版课表接口 xskbcx_cxXsKb.html?gnmkdm=N2151（返回 JSON，字段稳定）。
 *   2. 接口不可用时，回退解析页面中的课表表格 DOM（兼容 #kbgrid_table_0 / #kbtable 等）。
 *   3. 自动扫描同源 iframe（正方新版首页常用 iframe 承载课表页）。
 *   4. 全部失败时返回明确的错误提示，方便用户定位（未登录 / 不在课表页）。
 */
(function (global) {
  'use strict';

  var CN_DAY = { '一': 1, '二': 2, '三': 3, '四': 4, '五': 5, '六': 6, '日': 7, '天': 7 };
  var MAX_WEEK = 30;

  function normalizeText(value) {
    return String(value == null ? '' : value)
      .replace(/\u00a0|\u3000/g, ' ')
      .replace(/[\r\n\t]+/g, ' ')
      .replace(/[ ]{2,}/g, ' ')
      .trim();
  }

  function hashId(text) {
    var h = 5381;
    for (var i = 0; i < text.length; i++) {
      h = ((h << 5) + h + text.charCodeAt(i)) >>> 0;
    }
    return 'c' + h.toString(36);
  }

  /**
   * 解析周次字符串，例如：
   *   "1-16周" / "1-16(单周)" / "1-8周,10-16周" / "1-16周(双)" / "1,3,5周"
   * 返回升序去重的周次数组；无法识别时返回 null（表示全学期）。
   */
  function parseWeeks(input) {
    if (input == null) return null;
    var text = String(input)
      .replace(/[（]/g, '(')
      .replace(/[）]/g, ')')
      .replace(/[，、；;]/g, ',')
      .replace(/[－—–~～至]/g, '-')
      .replace(/\s+/g, '')
      .replace(/第/g, '')
      .replace(/周/g, '');
    if (!text) return null;

    var tokens = text.split(',');
    var set = {};
    var any = false;
    for (var i = 0; i < tokens.length; i++) {
      var token = tokens[i];
      if (!token) continue;
      var odd = /单/.test(token);
      var even = /双/.test(token);
      var m = token.match(/(\d+)(?:-(\d+))?/);
      if (!m) continue;
      var a = parseInt(m[1], 10);
      var b = m[2] ? parseInt(m[2], 10) : a;
      if (b < a) {
        var t = a;
        a = b;
        b = t;
      }
      for (var w = a; w <= b; w++) {
        if (odd && w % 2 === 0) continue;
        if (even && w % 2 === 1) continue;
        if (w >= 1 && w <= MAX_WEEK) {
          set[w] = true;
          any = true;
        }
      }
    }
    if (!any) return null;
    return Object.keys(set)
      .map(Number)
      .sort(function (x, y) {
        return x - y;
      });
  }

  /**
   * 解析节次字符串，例如 "1-2" / "第3-4节" / "5" / "1-2节"。
   */
  function parseSections(input) {
    if (input == null) return null;
    var text = String(input)
      .replace(/[（]/g, '(')
      .replace(/[）]/g, ')')
      .replace(/[－—–~～至]/g, '-')
      .replace(/第|节|\s+/g, '');
    var m = text.match(/(\d+)(?:-(\d+))?/);
    if (!m) return null;
    var start = parseInt(m[1], 10);
    var end = m[2] ? parseInt(m[2], 10) : start;
    if (end < start) {
      var t = start;
      start = end;
      end = t;
    }
    if (start < 1) start = 1;
    if (end < start) end = start;
    return { start: start, end: end };
  }

  function pick(raw, keys) {
    for (var i = 0; i < keys.length; i++) {
      var v = raw[keys[i]];
      if (v !== undefined && v !== null && String(v).trim() !== '') return v;
    }
    return '';
  }

  /**
   * 把一条原始课程记录规范化为 App 内部结构：
   * { id, name, teacher, room, day, start, end, weeks }
   */
  function normalizeCourse(raw) {
    if (!raw || typeof raw !== 'object') return null;

    var name = normalizeText(pick(raw, ['kcmc', 'kcname', 'courseName', 'name', 'title']));
    if (!name) return null;

    var day = parseInt(pick(raw, ['xqj', 'day', 'weekday', 'xingqi']), 10);
    if (!(day >= 1 && day <= 7)) return null;

    var sections = parseSections(pick(raw, ['jcs', 'jc', 'sections', 'section']));
    if (!sections) return null;

    var weeksRaw = pick(raw, ['zcd', 'zc', 'weeks', 'week']);
    var weeks = null;
    if (Array.isArray(weeksRaw)) {
      weeks = weeksRaw
        .map(Number)
        .filter(function (n) {
          return n >= 1 && n <= MAX_WEEK;
        })
        .sort(function (a, b) {
          return a - b;
        });
      if (!weeks.length) weeks = null;
    } else {
      weeks = parseWeeks(weeksRaw);
    }

    var teacher = normalizeText(pick(raw, ['xm', 'teacher', 'jsxm', 'teacherName']));
    teacher = teacher.replace(/[（(]主讲[)）]$/, '').trim();

    var room = normalizeText(pick(raw, ['cdmc', 'room', 'cd_name', 'classroom', 'place', 'location', 'jxdd']));

    var idSource = [name, teacher, room, day, sections.start, sections.end, weeks ? weeks.join(',') : 'all'].join('|');
    return {
      id: hashId(idSource),
      name: name,
      teacher: teacher,
      room: room,
      day: day,
      start: sections.start,
      end: sections.end,
      weeks: weeks
    };
  }

  /**
   * 同名同时间同地点的多条记录（例如按单双周拆成两条）合并周次。
   */
  function mergeCourses(list) {
    var map = {};
    var order = [];
    for (var i = 0; i < list.length; i++) {
      var c = list[i];
      if (!c) continue;
      var key = [c.name, c.teacher, c.room, c.day, c.start, c.end].join('|');
      if (!map[key]) {
        map[key] = c;
        order.push(key);
      } else {
        var old = map[key];
        if (old.weeks === null || c.weeks === null) {
          old.weeks = null;
        } else {
          var set = {};
          old.weeks.concat(c.weeks).forEach(function (w) {
            set[w] = true;
          });
          old.weeks = Object.keys(set)
            .map(Number)
            .sort(function (a, b) {
              return a - b;
            });
        }
      }
    }
    return order.map(function (k) {
      return map[k];
    });
  }

  function toPublicCourse(c) {
    return {
      id: c.id,
      name: c.name,
      teacher: c.teacher,
      room: c.room,
      day: c.day,
      start: c.start,
      end: c.end,
      weeks: c.weeks
    };
  }

  /**
   * 从正方课表接口返回的 JSON 中提取课程。
   * 兼容 {kbList:[...]}、{KbList:[...]}、{data:{kbList:[...]}} 以及直接数组。
   */
  function extractCoursesFromJson(data) {
    if (!data) return [];
    if (typeof data === 'string') {
      try {
        data = JSON.parse(data);
      } catch (e) {
        return [];
      }
    }
    var list = null;
    if (Array.isArray(data)) list = data;
    else if (Array.isArray(data.kbList)) list = data.kbList;
    else if (Array.isArray(data.KbList)) list = data.KbList;
    else if (data.data && Array.isArray(data.data.kbList)) list = data.data.kbList;
    if (!list || !list.length) return [];

    var courses = [];
    for (var i = 0; i < list.length; i++) {
      var c = normalizeCourse(list[i]);
      if (c) courses.push(c);
    }
    return mergeCourses(courses);
  }

  /* ------------------------------ DOM 解析 ------------------------------ */

  function parseDayText(text) {
    if (!text) return 0;
    var m = String(text).match(/(?:星期|周)\s*([一二三四五六日天])/);
    if (m) return CN_DAY[m[1]] || 0;
    return 0;
  }

  function isVisibleRect(rect) {
    return rect && (rect.width > 0 || rect.height > 0);
  }

  function findTimetableTable(doc) {
    if (!doc) return null;
    var selectors = ['#kbgrid_table_0', '#kbtable', 'table.kb_table', '#kbgrid_table', 'table.kbgrid-table', 'table.timetable'];
    for (var i = 0; i < selectors.length; i++) {
      var el = doc.querySelector(selectors[i]);
      if (el) return el;
    }
    var tables = doc.querySelectorAll('table');
    for (var j = 0; j < tables.length; j++) {
      if (isTimetableTable(tables[j])) return tables[j];
    }
    return null;
  }

  function isTimetableTable(table) {
    if (!table) return false;
    var text = table.textContent || '';
    var hits = 0;
    ['一', '二', '三', '四', '五', '六', '日'].forEach(function (d) {
      if (text.indexOf('星期' + d) >= 0 || text.indexOf('周' + d) >= 0) hits++;
    });
    return hits >= 4;
  }

  /**
   * 找到表头行中的「星期X」单元格，返回 { day: 单元格元素 }。
   */
  function findDayHeaderCells(table) {
    var cells = table.querySelectorAll('th, td');
    var byRow = [];
    var rowIndexMap = [];
    for (var i = 0; i < cells.length; i++) {
      var el = cells[i];
      var text = normalizeText(el.textContent);
      if (!text || text.length > 24) continue;
      var day = parseDayText(text);
      if (!day) continue;
      if (el.querySelector && el.querySelector('.kbcontent, .title')) continue;
      var row = el.parentElement;
      var idx = rowIndexMap.indexOf(row);
      if (idx === -1) {
        idx = byRow.length;
        rowIndexMap.push(row);
        byRow.push({ row: row, days: {} });
      }
      if (!byRow[idx].days[day]) byRow[idx].days[day] = el;
    }
    var best = null;
    var bestCount = 0;
    for (var r = 0; r < byRow.length; r++) {
      var count = Object.keys(byRow[r].days).length;
      if (count > bestCount) {
        bestCount = count;
        best = byRow[r];
      }
    }
    if (bestCount < 4) return null;
    return { row: best.row, days: best.days };
  }

  // 把单个课程块（可能包含多个以虚线分隔的课程）拆成 html 片段
  function splitBlockHtml(html) {
    return String(html || '').split(/-{4,}/);
  }

  // 把块内 html 转成逐行文本
  function htmlToLines(doc, html) {
    var tmp = doc.createElement('div');
    tmp.innerHTML = String(html || '')
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<\/(p|div|li)>/gi, '\n');
    var text = tmp.textContent || '';
    return text
      .replace(/\r/g, '')
      .split('\n')
      .map(function (line) {
        return normalizeText(line);
      })
      .filter(Boolean);
  }

  function textAfterIcon(icon) {
    if (!icon) return '';
    var out = '';
    var n = icon.nextSibling;
    while (n) {
      if (n.nodeType === 1 && /^BR$/i.test(n.tagName)) break;
      out += n.textContent || '';
      n = n.nextSibling;
    }
    return normalizeText(out);
  }

  function looksLikeWeeks(line) {
    return !!line && line.length <= 40 && /\d/.test(line) && /周/.test(line);
  }

  function stripLabel(line, labels) {
    for (var i = 0; i < labels.length; i++) {
      var re = new RegExp('^' + labels[i] + '\\s*[:：]?\\s*');
      if (re.test(line)) return line.replace(re, '').trim();
    }
    return line;
  }

  /**
   * 解析一个课程块的 DOM 元素，返回 { name, teacher, room, weeksText } 或 null。
   * 兼容正方新版带 glyphicon 图标的格式，以及普通的逐行文本格式。
   */
  function parseBlockElement(doc, el) {
    var titleEl = el.querySelector ? el.querySelector('.title') : null;
    var title = titleEl ? normalizeText(titleEl.textContent) : '';

    var weeksText = textAfterIcon(el.querySelector ? el.querySelector('.glyphicon-time, .icon-time') : null);
    var teacher = textAfterIcon(el.querySelector ? el.querySelector('.glyphicon-user') : null);
    var room = textAfterIcon(el.querySelector ? el.querySelector('.glyphicon-map-marker') : null);

    var lines = htmlToLines(doc, el.innerHTML);
    if (!lines.length && title) lines = [title];

    if (title && lines.length && lines[0] === title) lines.shift();
    if (!title) {
      for (var k = 0; k < lines.length; k++) {
        if (!looksLikeWeeks(lines[k])) {
          title = lines[k];
          lines.splice(k, 1);
          break;
        }
      }
    }

    var remaining = [];
    for (var i = 0; i < lines.length; i++) {
      var line = lines[i];
      if (!line || line === title) continue;
      if (looksLikeWeeks(line) && (!weeksText || line === weeksText)) {
        if (!weeksText) weeksText = line;
        continue;
      }
      if (teacher && line === teacher) continue;
      if (room && line === room) continue;
      if (!teacher && /^(任课教师|教师|老师)\s*[:：]?/.test(line)) {
        teacher = stripLabel(line, ['任课教师', '教师', '老师']);
        continue;
      }
      if (!room && /^(上课地点|地点|教室|场地)\s*[:：]?/.test(line)) {
        room = stripLabel(line, ['上课地点', '地点', '教室', '场地']);
        continue;
      }
      remaining.push(line);
    }

    // 正方新版块内顺序通常为：课程名 / 周次 / 教师 / 地点
    if (!teacher && remaining.length) teacher = remaining.shift();
    if (!room && remaining.length) room = remaining.shift();

    teacher = normalizeText(teacher).replace(/[（(]主讲[)）]$/, '');
    room = normalizeText(room);
    if (!title) return null;
    return { name: title, teacher: teacher, room: room, weeksText: weeksText };
  }

  /**
   * 从一个课表单元格中提取所有课程块。
   */
  function extractCellEntries(doc, cell) {
    var entries = [];
    var blocks = [];
    var nodes = cell.querySelectorAll ? cell.querySelectorAll('.kbcontent, .kbcontent1') : [];
    if (nodes && nodes.length) {
      for (var i = 0; i < nodes.length; i++) blocks.push(nodes[i]);
    } else if (!cell.querySelector || cell.querySelector('.title')) {
      blocks.push(cell);
    } else {
      // 单元格里没有 .kbcontent 时，把单元格本身当作块处理，内部再按虚线拆分
      blocks.push(cell);
    }

    for (var b = 0; b < blocks.length; b++) {
      var html = blocks[b].innerHTML || '';
      var parts = splitBlockHtml(html);
      for (var p = 0; p < parts.length; p++) {
        var partHtml = parts[p];
        var tmp = doc.createElement('div');
        tmp.innerHTML = partHtml;
        // 避免把整块单纯文本误判
        if (!normalizeText(tmp.textContent)) continue;
        var entry = parseBlockElement(doc, tmp);
        if (entry && entry.name) entries.push(entry);
      }
    }
    return entries;
  }

  /**
   * 计算每一行对应的节次范围。
   */
  function buildRowRangeResolver(doc, table, dayHeader, dataCells) {
    var layoutAvailable = false;
    var headerRects = {};
    var dayList = Object.keys(dayHeader.days);
    for (var i = 0; i < dayList.length; i++) {
      var rect = dayHeader.days[dayList[i]].getBoundingClientRect();
      if (isVisibleRect(rect)) {
        headerRects[dayList[i]] = rect;
        layoutAvailable = true;
      }
    }

    var rows = [];
    var allEls = table.querySelectorAll('tr');
    for (var r = 0; r < allEls.length; r++) {
      var tr = allEls[r];
      if (tr === dayHeader.row) continue;
      if (tr.closest && tr.closest('table') !== table) continue; // 跳过嵌套表格行
      if (tr.cells && tr.cells.length) rows.push(tr);
    }

    // 判断每一行是「大节」（如 1-2）还是「小节」（单节）
    var rowInfoCache = [];
    function getRowInfo(tr) {
      var idx = rowInfoCache.indexOf(tr);
      if (idx !== -1) return rowInfoCache[idx] && rowInfoCache[idx].info;
      // 先收集该行非星期列的文字
      var labelParts = [];
      var cells = tr.cells || [];
      for (var c = 0; c < cells.length; c++) {
        var td = cells[c];
        if (isDayHeaderCell(td)) continue;
        if (isDayCellByRect(td)) continue;
        var text = normalizeText(td.textContent);
        if (text && text.length <= 12) labelParts.push(text);
      }
      var label = labelParts.join(' ');
      var info = null;
      var m = label.match(/(\d+)\s*[-~]\s*(\d+)/);
      if (m) {
        var s = parseInt(m[1], 10);
        var e = parseInt(m[2], 10);
        if (e >= s) info = { start: s, end: e, unit: e - s + 1, ranged: true };
      }
      if (!info) {
        var single = label.match(/(\d+)/);
        if (single) {
          var n = parseInt(single[1], 10);
          if (n >= 1 && n <= 20) info = { start: n, end: n, unit: 1, ranged: false };
        }
      }
      rowInfoCache.push({ row: tr, info: info });
      return info;
    }

    function isDayHeaderCell(td) {
      var days = dayHeader.days;
      for (var d in days) {
        if (days[d] === td) return true;
      }
      return td.parentElement === dayHeader.row;
    }

    function dayFromRect(td) {
      if (!layoutAvailable) return 0;
      var rect = td.getBoundingClientRect();
      if (!isVisibleRect(rect)) return 0;
      var matchedDay = 0;
      var bestOverlap = 0;
      for (var d in headerRects) {
        var hr = headerRects[d];
        var overlap = Math.min(rect.right, hr.right) - Math.max(rect.left, hr.left);
        if (overlap > bestOverlap) {
          bestOverlap = overlap;
          matchedDay = Number(d);
        }
      }
      // 只有与星期表头列水平重叠的单元格才属于该天；
      // 节次标签列位于表头左侧，不会与任何星期列重叠，返回 0 表示不是课程单元格
      return matchedDay && bestOverlap > 0 ? matchedDay : 0;
    }

    function isDayCellByRect(td) {
      return dayFromRect(td) > 0;
    }

    // 兜底：无布局信息时按列索引对齐
    var dayCols = {};
    if (dayHeader && dayHeader.days) {
      for (var d in dayHeader.days) {
        dayCols[Number(d)] = dayHeader.days[d].cellIndex;
      }
    }
    function dayFromIndex(td) {
      for (var d in dayCols) {
        if (dayCols[d] === td.cellIndex) return Number(d);
      }
      return 0;
    }

    // 预先构建数据行列表（排除只有表头的行）
    var dataRows = [];
    for (var j = 0; j < rows.length; j++) {
      var tr = rows[j];
      if (tr === dayHeader.row) continue;
      var hasCell = false;
      for (var c2 = 0; c2 < tr.cells.length; c2++) {
        if (!isDayHeaderCell(tr.cells[c2])) {
          hasCell = true;
          break;
        }
      }
      if (hasCell) dataRows.push(tr);
    }

    // 估算：若所有行都无可用标签，则按行数推断每行节次
    function fallbackInfo(rowIndex) {
      var total = dataRows.length;
      if (total <= 6) {
        return { start: rowIndex * 2 + 1, end: rowIndex * 2 + 2, unit: 2, ranged: false };
      }
      return { start: rowIndex + 1, end: rowIndex + 1, unit: 1, ranged: false };
    }

    return {
      rowList: rows,
      dayFromRect: dayFromRect,
      dayFromIndex: dayFromIndex,
      layoutAvailable: layoutAvailable,
      getRowInfo: function (tr) {
        var info = getRowInfo(tr);
        if (info) return info;
        var idx = dataRows.indexOf(tr);
        if (idx === -1) idx = 0;
        return fallbackInfo(idx);
      }
    };
  }

  function parseTimetableElement(table) {
    if (!table || !table.querySelectorAll) return [];
    var doc = table.ownerDocument;
    var dayHeader = findDayHeaderCells(table);
    if (!dayHeader) return [];

    var resolver = buildRowRangeResolver(doc, table, dayHeader, null);
    var cells = table.querySelectorAll('td');
    var courses = [];

    for (var i = 0; i < cells.length; i++) {
      var td = cells[i];
      // 跳过表头行与嵌套表格
      if (td.parentElement === dayHeader.row) continue;
      if (td.closest && td.closest('table') !== table) continue;

      var day = resolver.layoutAvailable ? resolver.dayFromRect(td) : resolver.dayFromIndex(td);
      if (!day) continue;

      var entries = extractCellEntries(doc, td);
      if (!entries.length) continue;

      var row = td.parentElement;
      var info = resolver.getRowInfo(row);
      var rowStart = info.start;
      var rowEnd = info.end;

      for (var e = 0; e < entries.length; e++) {
        var entry = entries[e];
        var start = rowStart;
        var end = rowEnd;
        if (!info.ranged && td.rowSpan && td.rowSpan > 1) {
          end = start + td.rowSpan - 1;
        }
        if (end < start) end = start;
        var c = normalizeCourse({
          kcmc: entry.name,
          xm: entry.teacher,
          cdmc: entry.room,
          xqj: day,
          jcs: start + '-' + end,
          zcd: entry.weeksText || ''
        });
        if (c) courses.push(c);
      }
    }
    return mergeCourses(courses);
  }

  function parseDomTable(doc) {
    try {
      if (!doc) return [];
      var table = findTimetableTable(doc);
      if (!table) return [];
      return parseTimetableElement(table);
    } catch (e) {
      return [];
    }
  }

  /* ------------------------------ 页面 / 接口解析 ------------------------------ */

  function collectDocuments() {
    var docs = [];
    function visit(win, depth) {
      if (!win || depth > 2) return;
      try {
        if (win.document) docs.push(win.document);
      } catch (e) {}
      var count = 0;
      try {
        count = win.frames ? win.frames.length : 0;
      } catch (e) {}
      for (var i = 0; i < count; i++) {
        try {
          visit(win.frames[i], depth + 1);
        } catch (e) {}
      }
    }
    visit(global, 0);
    return docs;
  }

  function docHref(doc) {
    try {
      return String((doc.location && doc.location.href) || '');
    } catch (e) {
      return '';
    }
  }

  function scoreDocument(doc) {
    var score = 0;
    try {
      var href = docHref(doc);
      if (/xskbcx|xskbcx_cxXsgrkb/i.test(href)) score += 6;
      if (doc.querySelector('#kbgrid_table_0, #kbtable, table.kb_table, table.kbgrid-table')) score += 5;
      if (doc.querySelector('#xnm, #xqm')) score += 3;
      var txt = doc.body ? doc.body.textContent || '' : '';
      if (txt.indexOf('星期') >= 0) score += 1;
    } catch (e) {}
    return score;
  }

  function pickBestDocument(docs) {
    var best = docs[0] || global.document;
    var bestScore = -1;
    for (var i = 0; i < docs.length; i++) {
      var s = scoreDocument(docs[i]);
      if (s > bestScore) {
        bestScore = s;
        best = docs[i];
      }
    }
    return best;
  }

  function resolveJwglxtBase(doc) {
    var href = docHref(doc) || String((global.location && global.location.href) || '');
    var m = href.match(/^(https?:\/\/[^\/]+)(\/.*?)?\/jwglxt\//i);
    if (m) return m[1] + '/jwglxt';

    try {
      var links = doc.querySelectorAll('a[href*="jwglxt"], iframe[src*="jwglxt"], script[src*="jwglxt"]');
      for (var i = 0; i < links.length; i++) {
        var u = links[i].href || links[i].src || '';
        var mm = String(u).match(/^(https?:\/\/[^\/]+)(\/.*?)?\/jwglxt\//i);
        if (mm) return mm[1] + '/jwglxt';
      }
    } catch (e) {}

    var origin = '';
    try {
      origin = global.location.origin;
    } catch (e) {}
    if (!origin) origin = href.match(/^(https?:\/\/[^\/]+)/) ? href.match(/^(https?:\/\/[^\/]+)/)[1] : '';
    return origin + '/jwglxt';
  }

  function readSelect(doc, id) {
    try {
      var el = doc.getElementById(id);
      if (!el) return null;
      var value = el.value;
      if (value == null && el.getAttribute) value = el.getAttribute('value');
      value = value == null ? '' : String(value).trim();
      if (!value) return null;
      var label = '';
      if (el.tagName === 'SELECT' && el.options && el.selectedIndex >= 0) {
        label = normalizeText(el.options[el.selectedIndex].text);
      }
      return { value: value, label: label };
    } catch (e) {
      return null;
    }
  }

  function computeFallbackTerms(now) {
    var y = now.getFullYear();
    var m = now.getMonth() + 1;
    var yearStart = m >= 8 ? y : y - 1;
    var isFall = m >= 8 || m <= 1;
    var xqms = isFall ? ['3', '12', '16'] : ['12', '3', '16'];
    var years = [yearStart, yearStart - 1, yearStart + 1];
    var out = [];
    for (var i = 0; i < years.length; i++) {
      for (var j = 0; j < xqms.length; j++) {
        out.push({ xnm: String(years[i]), xqm: xqms[j], fromPage: false });
      }
    }
    return out;
  }

  function getTermCandidates(doc, docs) {
    var terms = [];
    var seen = {};
    function add(t) {
      var key = t.xnm + '|' + t.xqm;
      if (seen[key]) return;
      seen[key] = true;
      terms.push(t);
    }

    // 课表页面上的学年学期下拉框优先
    var targetDocs = [doc].concat(docs || []);
    for (var i = 0; i < targetDocs.length; i++) {
      var d = targetDocs[i];
      var xnm = readSelect(d, 'xnm');
      var xqm = readSelect(d, 'xqm');
      if (xnm && xqm) {
        add({ xnm: xnm.value, xqm: xqm.value, yearLabel: xnm.label, xqmLabel: xqm.label, fromPage: true });
      }
    }

    var fallback = computeFallbackTerms(new Date());
    for (var j = 0; j < fallback.length; j++) add(fallback[j]);
    return terms;
  }

  function buildTermName(term) {
    if (!term) return '';
    var parts = [];
    var year = term.yearLabel || term.xnm || '';
    if (/\d{4}\s*-\s*\d{4}/.test(year)) parts.push(year + '学年');
    else if (year) parts.push(year);
    var xqm = term.xqmLabel || '';
    if (/^\d+$/.test(xqm)) parts.push('第' + xqm + '学期');
    else if (xqm) parts.push(xqm);
    return normalizeText(parts.join(' '));
  }

  function fetchWithTimeout(url, options, timeoutMs) {
    return new Promise(function (resolve, reject) {
      var settled = false;
      var timer = setTimeout(function () {
        if (settled) return;
        settled = true;
        reject(new Error('请求超时'));
      }, timeoutMs);
      var p;
      try {
        p = global.fetch(url, options);
      } catch (e) {
        clearTimeout(timer);
        reject(e);
        return;
      }
      p.then(
        function (res) {
          res
            .text()
            .then(
              function (text) {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                resolve({ status: res.status, text: text, url: res.url || url });
              },
              function (err) {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                reject(err);
              }
            );
        },
        function (err) {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          reject(err);
        }
      );
    });
  }

  function looksLikeLoginHtml(text) {
    if (!text) return false;
    if (/kbList/i.test(text)) return false;
    return /login_slogin|id=["']dlmk["']|用户登录|统一身份认证|CASLogin|passWord|yhm/i.test(text);
  }

  async function fetchKbCourses(doc, base, docs) {
    var apiUrl = base + '/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151';
    var terms = getTermCandidates(doc, docs);
    var sawLogin = false;
    var lastError = '';
    var attempts = 0;

    for (var i = 0; i < terms.length && attempts < 10; i++) {
      var term = terms[i];
      // 页面上明确给出的学期只试一次；兜底学期最多尝试前 8 个
      if (!term.fromPage && attempts >= 8) break;
      attempts++;
      var body =
        'xnm=' + encodeURIComponent(term.xnm) + '&xqm=' + encodeURIComponent(term.xqm) + '&kzlx=ck';
      var res;
      try {
        res = await fetchWithTimeout(
          apiUrl,
          {
            method: 'POST',
            credentials: 'include',
            headers: {
              'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
              'X-Requested-With': 'XMLHttpRequest',
              'Accept': 'application/json, text/javascript, */*; q=0.01'
            },
            body: body
          },
          8000
        );
      } catch (e) {
        lastError = (e && e.message) || '网络错误';
        continue;
      }
      if (res.status === 404) {
        // 接口路径不存在，无需继续尝试
        return { courses: [], sawLogin: sawLogin, error: '课表接口不存在' };
      }
      var text = res.text || '';
      if (looksLikeLoginHtml(text)) {
        sawLogin = true;
        if (term.fromPage) break;
        continue;
      }
      var data = null;
      try {
        data = JSON.parse(text);
      } catch (e) {
        data = null;
      }
      if (!data) continue;
      var courses = extractCoursesFromJson(data);
      if (courses.length) {
        return {
          courses: courses,
          sawLogin: false,
          error: '',
          term: {
            xnm: term.xnm,
            xqm: term.xqm,
            name: buildTermName(term)
          }
        };
      }
    }
    return { courses: [], sawLogin: sawLogin, error: lastError };
  }

  function isLoginPage(doc) {
    try {
      var href = docHref(doc);
      if (/login_slogin|login\.html|cas\/login/i.test(href)) return true;
      if (doc.querySelector('#dlmk, input[type="password"]')) return true;
    } catch (e) {}
    return false;
  }

  async function parseZfSchedule() {
    var docs = collectDocuments();
    var doc = pickBestDocument(docs);
    if (!doc) {
      return { ok: false, message: '没有可解析的页面，请先在内置浏览器中打开教务系统课表页面。' };
    }

    var sawLogin = isLoginPage(doc);
    var apiError = '';
    var apiTried = false;

    try {
      var base = resolveJwglxtBase(doc);
      if (base && base !== 'null/jwglxt' && base !== '/jwglxt') {
        apiTried = true;
        var apiResult = await fetchKbCourses(doc, base, docs);
        if (apiResult.sawLogin) sawLogin = true;
        if (apiResult.error) apiError = apiResult.error;
        if (apiResult.courses && apiResult.courses.length) {
          return {
            ok: true,
            source: 'api',
            term: apiResult.term || null,
            courses: apiResult.courses.map(toPublicCourse)
          };
        }
      }
    } catch (e) {
      apiError = (e && e.message) || String(e);
    }

    // 接口失败时回退 DOM 表格解析
    var domCourses = [];
    for (var i = 0; i < docs.length; i++) {
      var list = parseDomTable(docs[i]);
      if (list.length) {
        domCourses = list;
        break;
      }
    }
    if (domCourses.length) {
      return {
        ok: true,
        source: 'dom',
        term: null,
        courses: domCourses.map(toPublicCourse)
      };
    }

    var message;
    if (sawLogin) {
      message = '当前尚未登录教务系统，或登录已失效。请先在内置浏览器中登录，进入「信息查询 → 我的课表」页面后再点击解析。';
    } else if (apiTried && apiError && apiError !== '课表接口不存在') {
      message = '未能获取课表数据（' + apiError + '）。请确认已进入正方教务的「我的课表」页面后重试。';
    } else {
      message = '未在页面中找到课程数据。请先进入正方教务的「信息查询 → 我的课表」页面，待课表显示出来后点击「解析课表」。';
    }
    return { ok: false, message: message };
  }

  parseZfSchedule.internals = {
    parseWeeks: parseWeeks,
    parseSections: parseSections,
    normalizeCourse: normalizeCourse,
    mergeCourses: mergeCourses,
    extractCoursesFromJson: extractCoursesFromJson,
    parseDomTable: parseDomTable,
    parseTimetableElement: parseTimetableElement,
    parseBlockElement: parseBlockElement,
    findTimetableTable: findTimetableTable,
    findDayHeaderCells: findDayHeaderCells,
    getTermCandidates: getTermCandidates,
    computeFallbackTerms: computeFallbackTerms,
    looksLikeLoginHtml: looksLikeLoginHtml,
    resolveJwglxtBase: resolveJwglxtBase,
    scoreDocument: scoreDocument,
    fetchKbCourses: fetchKbCourses,
    htmlToLines: htmlToLines,
    splitBlockHtml: splitBlockHtml
  };

  global.__parseZfSchedule = parseZfSchedule;
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = parseZfSchedule;
  }
})(typeof window !== 'undefined' ? window : typeof globalThis !== 'undefined' ? globalThis : this);