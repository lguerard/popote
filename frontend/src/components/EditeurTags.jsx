import { useState } from 'react'
import { useAuth } from '../auth'

const MAX_TAGS = 12

export function normalizeTag(raw) {
  return String(raw || '').trim().replace(/\s+/g, ' ').replace(/^[ #.,;]+|[ #.,;]+$/g, '').toLowerCase().slice(0, 40).trim()
}

export default function EditeurTags({
  tags = [],
  onChange,
  suggestions = [],
  disabled = false,
  placeholder,
  inputId,
}) {
  const { t } = useAuth()
  const [draft, setDraft] = useState('')
  const current = Array.isArray(tags) ? tags : []
  const currentKeys = new Set(current.map(tag => normalizeTag(tag)))

  const addTags = (rawValue) => {
    const pieces = String(rawValue || '').split(',')
    const next = [...current]
    const seen = new Set(currentKeys)
    let changed = false
    for (const piece of pieces) {
      const clean = normalizeTag(piece)
      if (!clean || seen.has(clean) || next.length >= MAX_TAGS) continue
      seen.add(clean)
      next.push(clean)
      changed = true
    }
    if (changed) onChange(next)
    setDraft('')
  }

  const removeTag = (index) => {
    onChange(current.filter((_, i) => i !== index))
  }

  const query = normalizeTag(draft)
  const filteredSuggestions = (Array.isArray(suggestions) ? suggestions : [])
    .filter(item => {
      const name = typeof item === 'string' ? item : item?.tag
      const key = normalizeTag(name)
      if (!key || currentKeys.has(key)) return false
      return !query || key.includes(query)
    })
    .slice(0, 12)

  return (
    <div className="space-y-2">
      {current.length > 0 && (
        <div className="flex flex-wrap gap-1.5">
          {current.map((tag, i) => (
            <span
              key={`${i}-${tag}`}
              className="inline-flex items-center gap-1 bg-orange-50 text-orange-800 border border-orange-200 text-xs font-medium px-2.5 py-1 rounded-full"
            >
              {tag}
              <button
                type="button"
                disabled={disabled}
                onClick={() => removeTag(i)}
                aria-label={t('detail.removeTag', { tag })}
                className="text-orange-500 hover:text-orange-800 leading-none disabled:opacity-40"
              >
                ×
              </button>
            </span>
          ))}
        </div>
      )}

      <div className="flex gap-2">
        <input
          id={inputId}
          type="text"
          value={draft}
          disabled={disabled || current.length >= MAX_TAGS}
          placeholder={placeholder || t('detail.tagPlaceholder')}
          onChange={(e) => {
            const val = e.target.value
            if (val.includes(',')) addTags(val)
            else setDraft(val)
          }}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              e.preventDefault()
              if (draft.trim()) addTags(draft)
            }
          }}
          className="flex-1 min-w-0 px-3 py-1.5 text-sm rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-orange-400 disabled:opacity-50"
        />
        <button
          type="button"
          disabled={disabled || !normalizeTag(draft) || current.length >= MAX_TAGS}
          onClick={() => addTags(draft)}
          className="px-3 py-1.5 text-sm font-medium rounded-lg bg-orange-600 text-cta-ink hover:bg-orange-700 disabled:opacity-40 transition-colors"
        >
          {t('detail.addTag')}
        </button>
      </div>

      {filteredSuggestions.length > 0 && current.length < MAX_TAGS && (
        <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
          <span className="text-xs text-gray-400">{t('detail.suggestedTags')}</span>
          {filteredSuggestions.map(item => {
            const name = typeof item === 'string' ? item : item.tag
            return (
              <button
                key={name}
                type="button"
                disabled={disabled}
                onClick={() => addTags(name)}
                className="px-2 py-0.5 text-xs rounded-full bg-gray-100 text-gray-600 hover:bg-orange-100 hover:text-orange-700 transition-colors disabled:opacity-40"
              >
                + {name}
              </button>
            )
          })}
        </div>
      )}
    </div>
  )
}
