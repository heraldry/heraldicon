(ns heraldicon.frontend.element.range
  (:require
   [clojure.string :as str]
   [heraldicon.frontend.element.core :as element]
   [heraldicon.frontend.element.value-mode-select :as value-mode-select]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.tooltip :as tooltip]
   [heraldicon.interface :as interface]
   [heraldicon.util.uid :as uid]
   [re-frame.core :as rf]
   [reagent.core :as r]))

(defn- round-to-step [value step]
  (let [decimals (count (second (str/split (str step) #"\.")))]
    (js/parseFloat (.toFixed value decimals))))

(defn range-input [_]
  (let [tmp-value (r/atom nil)
        focused? (r/atom false)]
    (fn [context & {:keys [value on-change disabled?]}]
      (when-let [option (interface/get-options context)]
        (let [component-id (uid/generate "range")
              current-value (interface/get-raw-data context)
              {:keys [inherited default min max integer? default-display-value]
               :ui/keys [label tooltip step auto-value-step]
               auto-value-key :ui/auto-value} option
              step (or step 1)
              auto-value (when (and (nil? value)
                                    auto-value-key)
                           (some-> (interface/get-auto-value auto-value-key context)
                                   (cond->
                                     integer? Math/round
                                     (not integer?) (round-to-step (or auto-value-step step)))))
              on-auto? (and (some? auto-value)
                            (nil? current-value))
              value (or value
                        current-value
                        auto-value
                        inherited
                        default
                        min)]
          [:div.ui-setting
           [:label {:for component-id} [tr label]
            [tooltip/info tooltip]]
           [:div.option
            [:input {:type "range"
                     :id component-id
                     :min min
                     :max max
                     :step step
                     :value value
                     :disabled disabled?
                     :on-change #(let [value (-> % .-target .-value js/parseFloat)
                                       value (if (js/isNaN value)
                                               nil
                                               value)
                                       value (if (and value
                                                      integer?)
                                               (Math/round value)
                                               value)]
                                   (if on-change
                                     (on-change value)
                                     (rf/dispatch [:set context value])))
                     :style {:width "10em"}}]
            [:input {:type "text"
                     :class (when (and on-auto?
                                       (not @focused?))
                              "auto-value")
                     :value (cond
                              @focused? @tmp-value
                              on-auto? auto-value
                              (and (nil? current-value)
                                   default-display-value) default-display-value
                              :else value)
                     :on-focus #(do
                                  (swap! tmp-value (fn [_] (str value)))
                                  (swap! focused? (fn [_] true)))
                     ;; the handler must exist before focus too: autofill and some mobile
                     ;; keyboards deliver input before the focus re-render
                     :on-change #(do
                                   (reset! tmp-value (-> % .-target .-value))
                                   (reset! focused? true))
                     :on-blur #(let [parsed-value (js/parseFloat @tmp-value)]
                                 (when-not (js/isNaN parsed-value)
                                   (let [value (if (and parsed-value
                                                        integer?)
                                                 (Math/round parsed-value)
                                                 parsed-value)]
                                     (if on-change
                                       (on-change value)
                                       (rf/dispatch-sync [:set context value]))))
                                 (swap! focused? (fn [_] false)))
                     :style {:display "inline-block"
                             :width "2em"
                             :margin-left "0.5em"}}]
            [value-mode-select/value-mode-select context
             :auto-value auto-value
             :disabled? disabled?
             :on-change on-change]]])))))

(defmethod element/element :ui.element/range [context]
  [range-input context])
