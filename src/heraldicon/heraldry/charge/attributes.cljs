(ns heraldicon.heraldry.charge.attributes
  (:require
   [heraldicon.options :as options]))

(def attitude-choices
  [[:string.charge.attitude/none :none]
   [:string.charge.attitude.group/beasts
    [:string.charge.attitude/cadent :cadent]
    [:string.charge.attitude/couchant :couchant]
    [:string.charge.attitude/courant :courant]
    [:string.charge.attitude/dormant :dormant]
    [:string.charge.attitude/pascuant :pascuant]
    [:string.charge.attitude/passant :passant]
    [:string.charge.attitude/rampant :rampant]
    [:string.charge.attitude/salient :salient]
    [:string.charge.attitude/segreant :segreant]
    [:string.charge.attitude/sejant :sejant]
    [:string.charge.attitude/sejant-erect :sejant-erect]
    [:string.charge.attitude/statant :statant]]
   [:string.charge.attitude.group/two-beasts
    [:string.charge.attitude/addorsed :addorsed]
    [:string.charge.attitude/combatant :combatant]
    [:string.charge.attitude/respectant :respectant]]
   [:string.charge.attitude.group/winged-creatures
    [:string.charge.attitude/closed :closed]
    [:string.charge.attitude/displayed :displayed]
    [:string.charge.attitude/in-her-piety :in-her-piety]
    [:string.charge.attitude/in-his-pride :in-his-pride]
    [:string.charge.attitude/issuant :issuant]
    [:string.charge.attitude/overt :overt]
    [:string.charge.attitude/recursant :recursant]
    [:string.charge.attitude/rising :rising]
    [:string.charge.attitude/vigilant :vigilant]
    [:string.charge.attitude/volant :volant]
    [:string.charge.attitude/vulning :vulning]]
   [:string.charge.attitude.group/sea-creatures
    [:string.charge.attitude/hauriant :hauriant]
    [:string.charge.attitude/naiant :naiant]
    [:string.charge.attitude/urinant :urinant]]
   [:string.charge.attitude.group/serpents
    [:string.charge.attitude/glissant :glissant]
    [:string.charge.attitude/nowed :nowed]]])

(def attitude-map
  (options/choices->map attitude-choices))

(def facing-choices
  [[:string.charge.facing/none :none]
   [:string.charge.facing/to-dexter :to-dexter]
   [:string.charge.facing/to-sinister :to-sinister]
   [:string.charge.facing/affronte :affronte]
   [:string.charge.facing/en-arriere :en-arriere]
   [:string.charge.facing/guardant :guardant]
   [:string.charge.facing/in-trian-aspect :in-trian-aspect]
   [:string.charge.facing/reguardant :reguardant]])

(def facing-map
  (options/choices->map facing-choices))

(def attribute-choices
  [[:string.charge.attribute.group/general
    [:string.charge.attribute/alerion :alerion]
    [:string.charge.attribute/erased :erased]
    [:string.charge.attribute/flammant :flammant]
    [:string.charge.attribute/pierced :pierced]
    [:string.charge.attribute/voided :voided]
    [:string.charge.attribute/vorant :vorant]
    [:string.charge.attribute/vulned :vulned]]
   [:string.charge.attribute.group/ornaments
    [:string.charge.attribute/mantling :mantling]
    [:string.charge.attribute/compartment :compartment]
    [:string.charge.attribute/supporter :supporter]]
   [:string.charge.attribute.group/tail
    [:string.charge.attribute/coward :coward]
    [:string.charge.attribute/defamed :defamed]
    [:string.charge.attribute/double-queued :double-queued]
    [:string.charge.attribute/tail-nowed :tail-nowed]
    [:string.charge.attribute/queue-fourche-saltire-reverse :queue-fourche-saltire-reverse]
    [:string.charge.attribute/queue-fourche-saltire :queue-fourche-saltire]
    [:string.charge.attribute/queue-fourche :queue-fourche]]])

(def attribute-map
  (options/choices->map attribute-choices))
