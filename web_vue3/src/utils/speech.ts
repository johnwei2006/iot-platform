/**
 * 浏览器语音播报（speechSynthesis，走系统本地语音引擎）。
 * 注意：speechSynthesis 不受 HTTPS 限制，HTTP 环境亦可播报。
 */

const AUTO_SPEAK_KEY = 'ai.autoSpeak';

export function speechSupported(): boolean {
  return typeof window !== 'undefined' && 'speechSynthesis' in window;
}

export function autoSpeakEnabled(): boolean {
  return localStorage.getItem(AUTO_SPEAK_KEY) === '1';
}

export function setAutoSpeak(enabled: boolean): void {
  if (enabled) {
    localStorage.setItem(AUTO_SPEAK_KEY, '1');
  } else {
    localStorage.removeItem(AUTO_SPEAK_KEY);
    stopSpeaking();
  }
}

/** 朗读前剥离 Markdown 语法：代码块、链接、表格与强调符号只留纯文本。 */
export function stripMarkdownForSpeech(text: string): string {
  return text
    .replace(/```[\s\S]*?```/g, ' 代码略。 ')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, '')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/^\s{0,3}#{1,6}\s+/gm, '')
    .replace(/\|/g, ' ')
    .replace(/[*_~>#]+/g, '')
    .replace(/\s+/g, ' ')
    .trim();
}

/** 优先选中文系统语音；开始朗读前会自动取消未完成的播报。 */
export function speak(text: string, onEnd?: () => void): boolean {
  if (!speechSupported() || !text.trim()) return false;
  stopSpeaking();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.lang = 'zh-CN';
  utterance.rate = 1;
  const voice = window.speechSynthesis.getVoices().find((item) => item.lang?.toLowerCase().startsWith('zh'));
  if (voice) utterance.voice = voice;
  if (onEnd) {
    utterance.onend = onEnd;
    utterance.onerror = onEnd;
  }
  window.speechSynthesis.speak(utterance);
  return true;
}

export function stopSpeaking(): void {
  if (speechSupported()) {
    window.speechSynthesis.cancel();
  }
}
