import { useEffect, useRef } from 'react'
import Editor, { type OnMount } from '@monaco-editor/react'
import { FileCode } from 'lucide-react'
import { EmptyState } from '@/components/ui/panel'
import { useSource } from '@/hooks/queries'
import { useUiStore } from '@/stores/uiStore'
import type { TraceEvent } from '@/types/trace'
import './monacoSetup'

type MonacoEditor = Parameters<OnMount>[0]

/** Read-only source of the class behind the selected event; jumps to and highlights its method. */
export default function SourcePanel({ event }: { event: TraceEvent | null }) {
  const className = event?.className ?? null
  const { data, isLoading, isError } = useSource(className)
  const theme = useUiStore((s) => s.theme)
  const editorRef = useRef<MonacoEditor | null>(null)
  const decorations = useRef<ReturnType<MonacoEditor['createDecorationsCollection']> | null>(null)

  const line = data && event?.methodName ? data.methodLines[event.methodName] : undefined

  const highlight = (editor: MonacoEditor) => {
    decorations.current?.clear()
    if (!line) return
    editor.revealLineInCenter(line)
    decorations.current = editor.createDecorationsCollection([
      {
        range: { startLineNumber: line, startColumn: 1, endLineNumber: line, endColumn: 1 },
        options: { isWholeLine: true, className: 'jdl-source-line' },
      },
    ])
  }

  useEffect(() => {
    if (editorRef.current) highlight(editorRef.current)
  }, [line, data]) // highlight only depends on these two

  if (!className || !className.startsWith('com.javadeeplab.')) {
    return (
      <EmptyState icon={<FileCode />} title="Kaynak kod yok">
        {className
          ? `${className} bir framework/JDK sınıfı. Sadece bu projenin sınıflarının kaynağı gösterilir.`
          : 'Bir sınıfa ait event seç (ör. ProductServiceImpl.patch()).'}
      </EmptyState>
    )
  }
  if (isLoading) return <EmptyState title="Kaynak yükleniyor…" />
  if (isError || !data) {
    return (
      <EmptyState icon={<FileCode />} title="Kaynak yüklenemedi">
        {className}
      </EmptyState>
    )
  }

  return (
    <div className="flex h-full flex-col">
      <p className="shrink-0 truncate border-b border-border px-3 py-1 font-mono text-[11px] text-muted">
        {data.path}
        {line ? `:${line}` : ''}
      </p>
      <div className="min-h-0 flex-1">
        <Editor
          language="java"
          value={data.content}
          theme={theme === 'dark' ? 'vs-dark' : 'vs'}
          onMount={(editor) => {
            editorRef.current = editor
            highlight(editor)
          }}
          options={{ readOnly: true, domReadOnly: true, minimap: { enabled: false }, fontSize: 12, scrollBeyondLastLine: false }}
        />
      </div>
    </div>
  )
}
