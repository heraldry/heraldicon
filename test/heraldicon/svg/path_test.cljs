(ns heraldicon.svg.path-test
  (:require
   ["paper" :as paper]
   [cljs.test :refer-macros [deftest is testing use-fixtures]]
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

(deftest modify-path-of-vanished-edge
  (testing "a bordure edge shrunk away keeps its empty shape instead of failing"
    (let [environment {:points {:fess {:x 50 :y 50}
                                :top {:x 50 :y 0}}}
          line {:type :engrailed :width 10 :height 1 :spacing 0 :offset 0
                :corner-damping-radius 0}]
      (is (= (closed-path/modify-path nil line environment) nil))
      (is (= (closed-path/modify-path "" line environment) "")))))
