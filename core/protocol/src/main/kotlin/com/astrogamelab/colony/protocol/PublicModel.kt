package com.astrogamelab.colony.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable data class Assignment(val version: Int, val colors: List<Int>)
@Serializable data class GameConfig(
    val seats: Int, val mode: String, val fair: Boolean = true, val gameType: String = "base",
    val scenarioId: String? = null, val profileId: String? = null, val rulesetVersion: Int? = null,
    val mapRevision: Int? = null, val assignment: Assignment? = null
)
@Serializable data class GraphTile(val id: String, val x: Int, val y: Int, val corners: List<String>, val sides: List<String>)
@Serializable data class Vertex(val id: String, val x: Int, val y: Int, val tiles: List<String>, val facilityCenter: Boolean = false)
@Serializable data class Edge(val id: String, val ends: List<String>, val tiles: List<String>, val spoke: Boolean = false)
@Serializable data class Bounds(val x: List<Int>, val y: List<Int>)
@Serializable data class Marker(val type: String, val at: String, val target: String? = null, val skip: Boolean = false)
@Serializable data class Geometry(
    val tiles: List<GraphTile>, val vertices: Map<String, Vertex>, val edges: Map<String, Edge>,
    val bounds: Bounds? = null, val markers: List<Marker> = emptyList(), val frame: Map<String,List<Double>> = emptyMap()
)
@Serializable data class PublicTile(val id: String, val resource: String, val number: Int? = null)
@Serializable data class Station(val edge: String, val resource: String)
@Serializable data class Building(val owner: Int? = null, val kind: String, val color: Int? = null, val baseTrack: String? = null, val perimeter: Boolean? = null)
@Serializable data class Inventory(val road: Int? = null, val habitat: Int? = null, val base: Int? = null, val rover: Int? = null, val perimeter: Int? = null, val ranks: List<Int>? = null, val bridge: Int? = null, val depot:Int?=null, val crew:Int?=null, val colonist:Int?=null)
@Serializable data class Tracks(val research: Int=0, val commerce: Int=0, val security: Int=0)
@Serializable data class PublicPlayer(val id: Int, val points: Int, val inventory: Inventory, val played: List<String> = emptyList(), val defender: Int? = null, val tracks: Tracks? = null, val vpCards: Int? = null, val missionVP: Map<String,Int>? = null)
@Serializable data class RaidRoll(val attack: Int? = null, val defense: Int? = null, val defended: Boolean? = null, val force: List<Int> = emptyList())
@Serializable data class Roll(val revision: Long? = null, val actor: Int? = null, val opening: Boolean = false, val event: String? = null, val blockedTile: String? = null, val dice: List<Int> = emptyList(), val raid: RaidRoll? = null)
@Serializable data class Award(val revision: Long? = null, val award: String? = null, val previous: Int? = null, val holder: Int? = null)
@Serializable data class Guardian(val owner: Int, val rank: Int, val ready: Boolean)
@Serializable data class Marauder(val position: Int, val arrivals: Int)
@Serializable data class Claim(val owner: Int, val vertex: String, val secured: Boolean? = null)
@Serializable data class Envoy(val owner: Int, val tile: String)
@Serializable data class Progress(val awards: List<String> = emptyList())
@Serializable data class Project(val id: Int, val level: Int)
@Serializable data class FleetLane(val start: String, val beach: String, val fort: String, val lairs: Int, val line: List<String>, val armour: List<JsonElement>)
@Serializable data class Fleet(val position: Int, val lanes: List<FleetLane>, val battle: JsonObject? = null, val raid: JsonObject? = null)
@Serializable data class ResearchSite(val at: String, val number: Int, val supply: Int, val linked: List<Int>)
@Serializable data class Research(val reserve: Int, val data: List<Int>, val sites: List<ResearchSite>)
@Serializable data class ExpeditionReward(val kind: String, val resource: String? = null)
@Serializable data class Expedition(val points: List<Int>, val rewards: Map<String, ExpeditionReward>)
@Serializable data class SupplyPods(val locations: List<String>, val secured: List<Int>)
@Serializable data class ProductionNumbers(val reserve: Int)
@Serializable data class Pipeline(val sites: Map<String,Boolean>, val complete: Boolean, val credits: List<Int>, val dry: List<String>, val basin: String? = null)
@Serializable data class Encounter(val vertex: String)
@Serializable data class Encounters(val locations: List<Encounter>, val counts: List<Int>, val crossed: List<Boolean>)
@Serializable data class Outbreak(val remaining: Int, val cleared: Int, val deployed: Int, val occupied: Map<String,Int>, val blockedRoads: List<String>, val blockedBuildings: List<String>)
@Serializable data class SurveySite(val id:String,val number:Int,val edges:List<String>,val vertices:List<String>,val center:List<Int> = emptyList())
@Serializable data class SurveyBasin(val id:String,val numbers:List<Int>)
@Serializable data class CarrierOrigin(val edge:String,val from:String,val to:String,val hub:String)
@Serializable data class FreightFacility(val type:String,val center:String,val spokes:List<String>)
@Serializable data class ProsperityGeometry(
    val surveySites:List<SurveySite> = emptyList(),val surveyBasins:List<SurveyBasin> = emptyList(),
    val canyonPaths:List<List<String>> = emptyList(),val bridgeSites:List<String> = emptyList(),val extraRolls:Map<String,List<Int>> = emptyMap(),
    val logisticsHubs:List<String> = emptyList(),val carrierOrigins:List<CarrierOrigin> = emptyList(),
    val guardianPosts:List<String> = emptyList(),val occupationSites:List<String> = emptyList(),
    val blockedVertices:List<String> = emptyList(),val facilitySites:Map<String,FreightFacility> = emptyMap()
)
@Serializable data class ProsperityPhase(val id:String?=null,val kind:String,val actor:Int,val turn:Int?=null)
@Serializable data class Survey(val contaminatedHolder:Int? = null,val winTargets:List<Int>)
@Serializable data class CreditStatus(val balances:List<Int>,val wealth:List<String?>)
@Serializable data class CarrierPiece(val edge:String,val from:String,val to:String)
@Serializable data class CarrierBid(val oxygen:Int,val food:Int)
@Serializable data class CarrierVote(val edge:String,val from:String)
@Serializable data class CarrierRound(val actor:Int,val bids:Map<String,CarrierBid>,val votes:Map<String,CarrierVote>)
@Serializable data class Carriers(val supply:Int,val pieces:List<CarrierPiece>,val round:CarrierRound? = null)
@Serializable data class Invasion(val occupation:Map<String,Int>,val guardians:Map<String,Guardian>,val captured:List<Int>)
@Serializable data class FreightHauler(val owner:Int,val position:String? = null,val level:Int,val movement:Int,val cargo:String? = null,val destination:String? = null,val delivered:Int,val deliveryReward:Int,val nextUpgrade:Map<String,Int>? = null)
@Serializable data class FreightObstacle(val id:Int,val edge:String)
@Serializable data class Freight(val haulers:List<FreightHauler>,val obstacles:List<FreightObstacle>)
@Serializable data class PublicView(
    val version: Int, val revision: Long, val config: GameConfig, val phase: String, val active: Int, val turn: Int,
    val geometry: Geometry, val tiles: List<PublicTile>, val stations: List<Station>,
    val roads: Map<String,Int>, val rovers: Map<String,Int> = emptyMap(), val buildings: Map<String,Building>,
    val dice: List<Int> = emptyList(), val lastRoll: Roll? = null, val lastAward: Award? = null,
    val players: List<PublicPlayer>, val actions: List<JsonElement> = emptyList(),
    val pirate: String? = null, val travel: String? = null, val primary: Int? = null,
    val role: String? = null, val cycle: Int? = null, val goal: Int? = null, val bonusValue: Int? = null,
    val army: Int? = null, val route: Int? = null, val winner: Int? = null, val winners: List<Int>? = null,
    val projects: List<Project?>? = null, val fleet: Fleet? = null, val research: Research? = null, val expedition: Expedition? = null,
    val units: Map<String,Guardian> = emptyMap(), val raid: Marauder? = null,
    val claimsByTrack: Map<String,Claim> = emptyMap(), val envoy: Envoy? = null, val progress: List<Progress>? = null,
    val supplyPods: SupplyPods? = null, val productionNumbers: ProductionNumbers? = null,
    val pipeline: Pipeline? = null, val encounters: Encounters? = null, val outbreak: Outbreak? = null,
    val prosperityGeometry: ProsperityGeometry? = null, val prosperityPhase: ProsperityPhase? = null,
    val survey: Survey? = null, val creditStatus: CreditStatus? = null,
    val bridges: Map<String,Int> = emptyMap(), val carriers: Carriers? = null,
    val invasion: Invasion? = null, val freight: Freight? = null,
    val discoveryGeometry: DiscoveryGeometry? = null, val discovery: Discovery? = null
)
@Serializable data class PublicSnapshot(val view: PublicView, val names: List<String>, val bots: List<Int>, val closed: String? = null)
@Serializable data class WatchGame(val id: String, val host: String, val config: GameConfig, val bots: List<JsonElement> = emptyList(), val `private`: Boolean = false, val players: List<LobbyPlayer> = emptyList(), val live: Boolean = false, val inviteStatus: String? = null, val inviter: String? = null)
@Serializable data class LobbyPlayer(val name: String, val ready: Boolean = false)
@Serializable data class HomeState(val name: String, val watchable: List<WatchGame> = emptyList(), val watchInvites: List<WatchGame> = emptyList())
@Serializable data class Admission(val id: String, val name: String, val protocol: Int, val ticket: String)
@Serializable data class DeviceChallenge(val code: String, val device: String, val expiresIn: Int, val interval: Int, val verificationUrl: String, val verificationUrlComplete: String)
@Serializable data class NativeGrant(val name: String, val expiresAt: Long, val grantExpiresAt: Long, val access: String, val refresh: String)
