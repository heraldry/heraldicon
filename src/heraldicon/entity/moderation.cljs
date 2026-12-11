(ns heraldicon.entity.moderation)

;; the reasons content is withheld for, following the content rules in the terms
(def categories
  [:banned-symbol
   :extremist-context
   :hate-or-harassment
   :copyright
   :false-attribution
   :spam
   :pornography
   :other])

(def category?
  (set categories))

;; what a reporter chooses from; the moderator decides the precise reason
(def report-categories
  [:offensive-or-extremist
   :copyright-or-attribution
   :spam
   :pornography
   :other])

(def report-category?
  (set report-categories))

(def category-label
  {:offensive-or-extremist :string.moderation.category/offensive-or-extremist
   :copyright-or-attribution :string.moderation.category/copyright-or-attribution
   :banned-symbol :string.moderation.category/banned-symbol
   :extremist-context :string.moderation.category/extremist-context
   :hate-or-harassment :string.moderation.category/hate-or-harassment
   :copyright :string.moderation.category/copyright
   :false-attribution :string.moderation.category/false-attribution
   :spam :string.moderation.category/spam
   :pornography :string.moderation.category/pornography
   :other :string.moderation.category/other})
