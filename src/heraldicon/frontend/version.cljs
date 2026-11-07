(ns heraldicon.frontend.version
  (:require
   [heraldicon.config :as config]
   [heraldicon.frontend.entity.form :as form]
   [heraldicon.frontend.js-event :as js-event]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.macros :as macros]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [taoensso.timbre :as log]))

(def ^:private latest-commit-path
  [:ui :version :latest-commit])

(def ^:private dismissed-commit-path
  [:ui :version :dismissed-commit])

(def ^:private check-interval-ms
  (* 15 60 1000))

(def ^:private min-check-interval-ms
  (* 60 1000))

(rf/reg-sub ::new-version?
  (fn [db _]
    (let [latest-commit (get-in db latest-commit-path)]
      (and (some? latest-commit)
           (not= latest-commit (config/get :commit))))))

(rf/reg-sub ::show-banner?
  :<- [::new-version?]
  :<- [:get latest-commit-path]
  :<- [:get dismissed-commit-path]

  (fn [[new-version? latest-commit dismissed-commit] _]
    (and new-version?
         (not= latest-commit dismissed-commit))))

(macros/reg-event-db ::set-latest-commit
  (fn [db [_ commit]]
    (assoc-in db latest-commit-path commit)))

(macros/reg-event-db ::dismiss
  (fn [db _]
    (assoc-in db dismissed-commit-path (get-in db latest-commit-path))))

(defn- check! []
  (-> (js/fetch "/js/version.json" #js {:cache "no-cache"})
      (.then (fn [^js response]
               (when (.-ok response)
                 (.json response))))
      (.then (fn [^js data]
               (when-let [commit (some-> data .-commit)]
                 (rf/dispatch [::set-latest-commit commit]))))
      (.catch (fn [error]
                (log/debug :version-check-failed error)))))

(defonce ^:private last-check-ms
  (atom 0))

(defn- check-when-due! [interval-ms]
  (let [now (js/Date.now)]
    (when (and (= (.-visibilityState js/document) "visible")
               (>= (- now @last-check-ms) interval-ms))
      (reset! last-check-ms now)
      (check!))))

(defonce ^:private full-load-on-navigation
  (atom nil))

(defn full-load-on-navigation?
  "Whether the next link navigation should load the page from the server, to pick up a new
  version, because no form has unsaved changes."
  []
  (some-> @full-load-on-navigation deref))

(defn start []
  ;; dev builds have no commit and no version.json
  (when (not= (config/get :commit) "unknown")
    ;; a tracked reaction gives the router's click handler a reactive context for the subscriptions
    (reset! full-load-on-navigation (r/track! #(and @(rf/subscribe [::new-version?])
                                                    (not @(rf/subscribe [::form/any-unsaved-changes?])))))
    (js/setInterval #(check-when-due! check-interval-ms) min-check-interval-ms)
    (.addEventListener js/document "visibilitychange" #(check-when-due! min-check-interval-ms))))

(defn banner []
  (when @(rf/subscribe [::show-banner?])
    [:div.banner.info
     [:i.fas.fa-sync-alt]
     ;; the span keeps the text inline, flex would drop the whitespace before the link
     [:span
      [tr :string.banner/new-version]
      " "
      [:a {:href "#"
           :on-click (js-event/handled #(.reload js/location))}
       [tr :string.banner/reload]]]
     [:button.banner-close
      {:type "button"
       :title (tr :string.button/close)
       :on-click #(rf/dispatch [::dismiss])}
      [:i.fas.fa-times]]]))
