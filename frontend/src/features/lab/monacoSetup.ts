/**
 * Monaco from the LOCAL bundle — no CDN (works offline, nothing leaves localhost).
 * Only the core editor, the Java tokenizer and the base worker are loaded.
 */
import { loader } from '@monaco-editor/react'
import * as monaco from 'monaco-editor/editor/editor.api'
import 'monaco-editor/languages/definitions/java/register'
import EditorWorker from 'monaco-editor/editor/editor.worker?worker'

self.MonacoEnvironment = {
  getWorker: () => new EditorWorker(),
}

loader.config({ monaco })
