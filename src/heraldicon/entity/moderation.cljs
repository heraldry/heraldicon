(ns heraldicon.entity.moderation)

;; the reasons content is withheld for, following the content rules in the terms
(def categories
  [:banned-symbol
   :extremist-context
   :hate-or-harassment
   :copyright
   :false-attribution
   :spam
   :other])

(def category?
  (set categories))

(def category-label
  {:banned-symbol :string.moderation.category/banned-symbol
   :extremist-context :string.moderation.category/extremist-context
   :hate-or-harassment :string.moderation.category/hate-or-harassment
   :copyright :string.moderation.category/copyright
   :false-attribution :string.moderation.category/false-attribution
   :spam :string.moderation.category/spam
   :other :string.moderation.category/other})
