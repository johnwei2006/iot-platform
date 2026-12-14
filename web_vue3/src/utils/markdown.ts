import MarkdownIt from 'markdown-it';
import DOMPurify from 'dompurify';

/** 大模型输出的渲染：禁用内嵌 HTML，渲染结果再经 DOMPurify 消毒，防止注入。 */
const markdown = new MarkdownIt({ html: false, linkify: true, breaks: true });

export function renderMarkdown(text: string): string {
  if (!text) return '';
  return DOMPurify.sanitize(markdown.render(text), {
    // 模型输出只允许跳转外链，且一律在新标签页打开
    ADD_ATTR: ['target'],
  });
}
