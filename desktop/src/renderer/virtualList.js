/**
 * Alya Beat Desktop — High-FPS Virtualized Track List
 * Renders only visible rows + 10-row overscan buffer using GPU-accelerated translate3d positioning.
 * Handles 5,000+ tracks at locked 60-120fps with minimal DOM & RAM footprint.
 */

export class VirtualTrackList {
  constructor(scrollContainer, {
    rowHeight = 56,
    overscan = 10,
    renderRow,
    emptyElement = null,
  } = {}) {
    this.container = scrollContainer;
    this.rowHeight = rowHeight;
    this.overscan = overscan;
    this.renderRow = renderRow;
    this.emptyElement = emptyElement;

    this.items = [];
    this.activeTrackId = null;
    this.isPlaying = false;
    this.likedSet = new Set();

    this.spacer = document.createElement('div');
    this.spacer.className = 'vlist-spacer';
    this.spacer.style.position = 'relative';
    this.spacer.style.width = '100%';
    this.spacer.style.willChange = 'contents';

    this.viewport = document.createElement('div');
    this.viewport.className = 'vlist-viewport';
    this.viewport.style.position = 'relative';
    this.viewport.style.width = '100%';
    this.spacer.appendChild(this.viewport);

    this.container.innerHTML = '';
    this.container.appendChild(this.spacer);

    this._renderedNodes = new Map(); // index -> HTMLElement
    this._rafPending = false;
    this._lastStart = -1;
    this._lastEnd = -1;

    this._onScroll = () => {
      if (!this._rafPending) {
        this._rafPending = true;
        requestAnimationFrame(() => {
          this._rafPending = false;
          this.render(false);
        });
      }
    };

    this.container.addEventListener('scroll', this._onScroll, { passive: true });
    this._ro = new ResizeObserver(() => this.render(true));
    this._ro.observe(this.container);
  }

  setData(items, { activeTrackId = this.activeTrackId, isPlaying = this.isPlaying, likedSet = this.likedSet } = {}) {
    this.items = Array.isArray(items) ? items : [];
    this.activeTrackId = activeTrackId;
    this.isPlaying = isPlaying;
    this.likedSet = likedSet instanceof Set ? likedSet : new Set();

    const totalHeight = this.items.length * this.rowHeight;
    this.spacer.style.height = `${totalHeight}px`;

    if (this.emptyElement) {
      this.emptyElement.style.display = this.items.length === 0 ? 'flex' : 'none';
    }

    // Clear recycled nodes when dataset changes to guarantee accurate row bindings
    this._clearNodes();
    this._lastStart = -1;
    this._lastEnd = -1;
    this.render(true);
  }

  setPlaybackState(activeTrackId, isPlaying, likedSet) {
    this.activeTrackId = activeTrackId;
    this.isPlaying = isPlaying;
    if (likedSet instanceof Set) this.likedSet = likedSet;
    for (const [idx, node] of this._renderedNodes.entries()) {
      const item = this.items[idx];
      if (!item) continue;
      const isActive = item.id === this.activeTrackId;
      node.classList.toggle('is-active', isActive);
      node.classList.toggle('is-playing', isActive && this.isPlaying);
      const likeBtn = node.querySelector('[data-action="like"]');
      if (likeBtn) {
        const liked = this.likedSet.has(item.id);
        likeBtn.classList.toggle('is-liked', liked);
        likeBtn.setAttribute('aria-pressed', liked ? 'true' : 'false');
      }
    }
  }

  _clearNodes() {
    for (const node of this._renderedNodes.values()) {
      node.remove();
    }
    this._renderedNodes.clear();
  }

  render(force = false) {
    const count = this.items.length;
    if (count === 0) {
      this._clearNodes();
      return;
    }

    const scrollTop = this.container.scrollTop || 0;
    const height = this.container.clientHeight || 600;
    const startIdx = Math.max(0, Math.floor(scrollTop / this.rowHeight) - this.overscan);
    const visibleCount = Math.ceil(height / this.rowHeight);
    const endIdx = Math.min(count - 1, startIdx + visibleCount + this.overscan * 2);

    if (!force && startIdx === this._lastStart && endIdx === this._lastEnd) return;
    this._lastStart = startIdx;
    this._lastEnd = endIdx;

    // Remove out-of-window DOM nodes
    for (const [idx, node] of this._renderedNodes.entries()) {
      if (idx < startIdx || idx > endIdx) {
        node.remove();
        this._renderedNodes.delete(idx);
      }
    }

    // Mount missing in-window nodes
    const frag = document.createDocumentFragment();
    for (let idx = startIdx; idx <= endIdx; idx += 1) {
      if (this._renderedNodes.has(idx)) continue;
      const item = this.items[idx];
      const node = this.renderRow(item, idx, {
        isActive: item.id === this.activeTrackId,
        isPlaying: item.id === this.activeTrackId && this.isPlaying,
        isLiked: this.likedSet.has(item.id),
      });
      node.style.position = 'absolute';
      node.style.top = '0';
      node.style.left = '0';
      node.style.right = '0';
      node.style.height = `${this.rowHeight}px`;
      node.style.transform = `translate3d(0, ${idx * this.rowHeight}px, 0)`;
      this._renderedNodes.set(idx, node);
      frag.appendChild(node);
    }
    this.viewport.appendChild(frag);
  }

  destroy() {
    this.container.removeEventListener('scroll', this._onScroll);
    this._ro.disconnect();
    this._clearNodes();
  }
}
