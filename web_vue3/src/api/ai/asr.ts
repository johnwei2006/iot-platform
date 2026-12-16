import { aiHttp, unwrapAi, withOrg } from './client';

/** 浏览器录音上传 → iot-ai /asr/transcribe（百炼 qwen3-asr）→ 文本。 */
export function transcribeAudio(orgCode: string, blob: Blob): Promise<string> {
  const form = new FormData();
  form.append('file', blob, 'speech.webm');
  return unwrapAi<{ text: string }>(
    aiHttp.post(withOrg('/asr/transcribe', orgCode), form, {
      headers: { 'Content-Type': 'multipart/form-data' },
    }),
  ).then((data) => data.text);
}
