(ns heraldicon.frontend.js-event)

(defn stop-propagation
  ([] (stop-propagation nil))
  ([f] (fn [event]
         (.stopPropagation event)
         (when f
           (f event)))))

(defn prevent-default
  ([] (prevent-default nil))
  ([f] (fn [event]
         (.preventDefault event)
         (when f
           (f event)))))

(defn handled
  ([] (handled nil))
  ([f] (-> f
           stop-propagation
           prevent-default)))

(defn composing?
  "Whether a React keyboard event is part of an IME composition. React's
  synthetic event doesn't carry isComposing, so read it from the native event."
  [^js event]
  (.. event -nativeEvent -isComposing))

(defn enter?
  "Whether a React keydown event is a plain Enter. .-code is the physical key,
  which virtual keyboards often leave empty, and an Enter that confirms an IME
  composition must not count."
  [^js event]
  (and (= (.-key event) "Enter")
       (not (composing? event))))
