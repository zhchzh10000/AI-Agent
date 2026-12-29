/**
 * 部分上游（或模型）会把「工具调用」协议片段写进 assistant 的纯文本正文（例如 DSML 包裹的 function_calls），
 * 而非走独立侧带/JSON。技能聊天页只消费 chat.completion.chunk 的 delta.content，故需在此剥离以免污染 UI。
 *
 * 兼容常见分隔符：ASCII | 与全角 ｜（U+FF5C）。
 */
const DSML_SEP = '[\\|｜]'

export function stripSkillAssistantLeakMarkup(text) {
  if (text == null || text === '') return ''
  let t = String(text)
  const block = new RegExp(
    '<' +
      DSML_SEP +
      'DSML' +
      DSML_SEP +
      'function_calls\\s*>' +
      '[\\s\\S]*?' +
      '</\\s*' +
      DSML_SEP +
      '\\s*DSML\\s*' +
      DSML_SEP +
      '\\s*function_calls\\s*>',
    'gi'
  )
  let prev
  do {
    prev = t
    t = t.replace(block, '')
  } while (prev !== t)
  // 未成对闭合时可能残留单行标签，尽量清掉
  t = t.replace(new RegExp('<' + DSML_SEP + 'DSML' + DSML_SEP + '[^>\\n]+>', 'gi'), '')
  t = t.replace(new RegExp('</\\s*' + DSML_SEP + '\\s*DSML\\s*' + DSML_SEP + '[^>\\n]+>', 'gi'), '')
  return t
}
