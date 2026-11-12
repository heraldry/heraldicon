(ns heraldicon.svg.path-test
  (:require
   ["paper" :as paper]
   [cljs.test :refer-macros [deftest is testing use-fixtures]]
   [heraldicon.heraldry.escutcheon :as escutcheon]
   [heraldicon.heraldry.line.closed-path :as closed-path]
   [heraldicon.svg.path :as path]))

;; the parsed paths need a paper.js project to live in
(use-fixtures :once
  {:before (fn []
             (doto (paper/PaperScope.)
               (.setup (paper/Size. 500 500))))})

(deftest sample-path-without-curves
  (testing "a shape shrunk away entirely leaves nothing to sample"
    (doseq [shape [nil "" "M10,10"]]
      (is (= (path/sample-path shape :num-points 20) []))
      (is (= (path/sample-path shape :start-offset 0 :precision 0.1) [])))))

(defn- area [shape]
  (if (seq shape)
    (Math/abs (.-area (paper/Path. shape)))
    0))

(defn- escutcheon-shape [escutcheon-type]
  (:shape (escutcheon/data escutcheon-type 1 1 false 0.3 0.3)))

(deftest shrink-shape-keeps-going
  (testing "concave rounded corners no longer collapse the shape early"
    ;; a pale-like part with rounded notches, from a Sentry report; stepwise
    ;; offsetting left nothing beyond a distance of 7
    (let [shape (str "M114.28572,0c-3.94489,0 -7.14286,3.19797 -7.14286,7.14286v100"
                     "c0,3.94489 -3.19797,7.14286 -7.14286,7.14286h-35.71429"
                     "c-3.94149,0 -7.13734,3.19245 -7.14285,7.13265v-121.41837z")]
      (is (< 2700 (area (path/shrink-shape shape 10 :round)) 2950))
      (is (< 650 (area (path/shrink-shape shape 20 :round)) 850))))

  (testing "escutcheons that collapsed before shrink properly"
    (is (< 2700 (area (path/shrink-shape (escutcheon-shape :community-playful) 20 :round)) 3000)))

  (testing "an offset that loops on an intricate outline isn't used"
    (is (< (area (path/shrink-shape (escutcheon-shape :community-orcish) 25 :round)) 1200))))

(deftest modify-path-of-vanished-edge
  (testing "a bordure edge shrunk away keeps its empty shape instead of failing"
    (let [environment {:points {:fess {:x 50 :y 50}
                                :top {:x 50 :y 0}}}
          line {:type :engrailed :width 10 :height 1 :spacing 0 :offset 0
                :corner-damping-radius 0}]
      (is (= (closed-path/modify-path nil line environment) nil))
      (is (= (closed-path/modify-path "" line environment) "")))))

(deftest modify-path-without-line-pattern
  (testing "a line without a known type, from a Sentry report, leaves the edge as it is"
    (let [environment {:points {:fess {:x 50 :y 50}
                                :top {:x 50 :y 0}}}
          shape "M10,10h80v80h-80z"]
      (doseq [line [nil {} {:type :no-such-line :width 10}]]
        (is (= (closed-path/modify-path shape line environment :outer-shape? true) shape))))))

(defn- path-length [shape]
  (.-length (paper/Path. shape)))

(deftest round-corners-across-the-start
  (testing "a corner where the path starts, from a Sentry report; small radii threw"
    (doseq [[escutcheon-type distance] [[:community-orcish2 1]
                                        [:community-pennant 1]
                                        [:community-owlfolk 3]]
            radius [0.2 0.5 1 4]]
      (let [shape (path/shrink-shape (escutcheon-shape escutcheon-type) distance :round)]
        (is (< 0.9 (/ (path-length (path/round-corners shape radius 0)) (path-length shape)) 1.01))))))
